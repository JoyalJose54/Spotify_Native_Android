"""
Finds copies of the same recording. A copy of the app's SongDuplicateMatcher.kt: keep the two in step.

Titles are reduced to the song's name (no "Official Video", "(From ...)", channel names), and two songs
only match when their names are the same or nearly so AND the artist, length or film agrees.
A remix, cover, slowed or live version is a different recording and never matches the original.
"""
import re
import unicodedata

VERSION_WORDS = {
    "remix", "slowed", "reverb", "sped", "speed", "nightcore", "live", "acoustic", "instrumental",
    "karaoke", "cover", "unplugged", "reprise", "lofi", "mashup", "male", "female", "8d",
    "extended", "bgm", "dj", "duet", "sad", "reprised", "orchestral", "piano", "flute", "violin", "guitar",
}
NOISE = re.compile(
    r"\b(official|lyrics?|lyrical|music|video|audio|full|song|songs|hd|hq|4k|8k|visuali[sz]er|"
    r"title track|from|feat|ft|featuring|prod|with|new|latest|malayalam|tamil|telugu|hindi|"
    r"kannada|english|film|movie|movies|ost|soundtrack|original|motion picture|track|single|"
    r"theme|promo|teaser|out now|exclusive|premiere|scene)\b"
)
WORD = re.compile(r"[^\W_]+")
TITLE_END = re.compile(r"\s[|｜⧸]\s?|\s?[|｜⧸]\s")
SEGMENT = re.compile(r"\s?[|｜⧸]\s?")
BRACKETS = re.compile(r"[(\[{][^)\]}]*[)\]}]")
FROM_FILM = re.compile(r"[(\[]\s*from\s+([^)\]]*)[)\]]")
FEAT_TAIL = re.compile(r"\s(?:feat|ft)\.?\s.*$")
QUOTES = re.compile(r"[\"“”'‘’]")
DASH = re.compile(r"\s[-–—:]\s")
ARTIST_SPLIT = re.compile(r"\s*(?:,|\band\b|;|/| x | feat\.? | ft\.? |&)\s*")


def _fold(text):
    text = unicodedata.normalize("NFKD", text or "")
    return "".join(c for c in text if not unicodedata.combining(c)).lower().replace("&", " and ")


def _words(text):
    return WORD.findall(text)


def _artist_names(artist):
    a = _fold(re.sub(r" - Topic$", "", artist or ""))
    return {"".join(_words(p)) for p in ARTIST_SPLIT.split(a) if len("".join(_words(p))) > 2}


def _song_names(title, artists):
    t = TITLE_END.split(_fold(title))[0]
    t = QUOTES.sub("", FEAT_TAIL.sub(" ", BRACKETS.sub(" ", t)))
    parts = [p for p in DASH.split(t) if p.strip()]
    result = set()
    for candidate in [t] + (parts if len(parts) > 1 else []):
        kept = [w for w in _words(NOISE.sub(" ", candidate)) if w not in VERSION_WORDS]
        if not kept:
            continue
        joined = "".join(kept)
        is_artist_side = len(parts) > 1 and candidate in parts and any(
            joined == a or (len(a) > 3 and joined in a) for a in artists)
        if not is_artist_side:
            result.add(" ".join(kept))
    return result


def _film_names(title):
    t = _fold(title)
    segments = SEGMENT.split(t)[1:] + [m.group(1) for m in FROM_FILM.finditer(t)]
    return {w for w in ("".join(_words(NOISE.sub(" ", s))) for s in segments) if len(w) >= 4}


def features(title, artist, duration_ms=0, video_id="", stream_url=""):
    artists = _artist_names(artist)
    return {
        "names": _song_names(title, artists),
        "versions": {w for w in _words(_fold(title)) if w in VERSION_WORDS},
        "artists": artists,
        "films": _film_names(title),
        "seconds": (duration_ms or 0) / 1000,
        "video_id": video_id or "",
        "stream_url": stream_url or "",
    }


def _edit_distance(a, b):
    previous = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        current = [i]
        for j, cb in enumerate(b, 1):
            current.append(min(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + (ca != cb)))
        previous = current
    return previous[-1]


def _similarity(a, b):
    if a == b:
        return 1.0
    longer = max(len(a), len(b))
    if min(len(a), len(b)) < 6 or abs(len(a) - len(b)) > longer * 0.2:
        return 0.0
    return 1.0 - _edit_distance(a, b) / longer


def _starts_the_other(a, b):
    short, long = (a, b) if len(a) <= len(b) else (b, a)
    return " " in short and long.startswith(short + " ")


def _same_artist(a, b):
    return any(x == y or (min(len(x), len(y)) > 4 and (x in y or y in x)) for x in a for y in b)


def _same_film(a, b):
    return any(x == y or (min(len(x), len(y)) >= 6 and (x.startswith(y) or y.startswith(x))) for x in a for y in b)


def compare(a, b):
    """Returns (is_sure, reason) when a and b are the same recording, else None."""
    if a["video_id"] and a["video_id"] == b["video_id"]:
        return True, "Same YouTube video"
    if a["stream_url"] and a["stream_url"] == b["stream_url"]:
        return True, "Same audio file"
    if a["versions"] != b["versions"] or not a["names"] or not b["names"]:
        return None

    score, name, partial = 0.0, "", False
    for x in a["names"]:
        for y in b["names"]:
            s = _similarity(x, y)
            if s > score:
                score, name = s, x
            partial = partial or _starts_the_other(x, y)
    if score < 0.88 and not partial:
        return None

    gap = abs(a["seconds"] - b["seconds"]) if a["seconds"] > 0 and b["seconds"] > 0 else None
    artist = _same_artist(a["artists"], b["artists"])
    film = _same_film(a["films"], b["films"])
    exact = score == 1.0

    if exact and film:
        if gap is None or gap <= 20:
            return True, f'Same name "{name}" from the same film'
        return False, f'Same name "{name}" from the same film, but different lengths'
    if gap is not None and gap > 20:
        return None
    if exact and artist and (gap is None or gap <= 8):
        return True, f'Same name "{name}" by the same artist'
    if exact and gap is not None and gap <= 2:
        return True, f'Same name "{name}" and same length'
    if score >= 0.88 and artist and (gap is None or gap <= 15):
        return False, "Similar name by the same artist"
    if score >= 0.88 and film:
        return False, "Similar name from the same film"
    if partial and (artist or film) and (gap is None or gap <= 8):
        return False, "One name is part of the other"
    if exact and gap is not None and gap <= 6:
        return False, f'Same name "{name}", similar length'
    return None
