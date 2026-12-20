"""
Finds the right cover for a song and makes it square.

Order of preference:
    1. Apple Music artwork, only when the result is checked to be the same song
    2. Album art from the song's official "- Topic" video on YouTube, checked the same way
    3. The song's own YouTube picture, shown whole on a blurred background

A missing cover is better than another song's cover, so anything that can't be checked is refused.
"""

from __future__ import annotations

import io
import logging
import re
import time
import unicodedata
from dataclasses import dataclass
from difflib import SequenceMatcher

import requests

log = logging.getLogger("youtube_backend")

COVER_SIZE = 1000
MIN_TITLE_MATCH = 0.88
MAX_LENGTH_GAP_MS = 2000

# Record labels and filler that say nothing about who sings the song
_LABEL_WORDS = {
    "music", "records", "official", "india", "south", "north", "sony", "vevo", "studios", "studio",
    "entertainment", "channel", "topic", "audio", "video", "songs", "song", "lyrics", "lyric", "label",
    "series", "saregama", "think", "company", "films", "and", "more", "ft", "feat", "featuring", "the",
    "full", "from", "with", "by", "of", "unknown", "artist", "various", "artists", "malayalam", "tamil",
    "hindi", "telugu", "kannada", "movie",
}
_ALBUM_WORDS = {"original", "motion", "picture", "soundtrack", "single", "ep", "deluxe", "album", "score", "version"}
# A recording marked with one of these is a different recording from one that isn't
_VERSION_WORDS = {
    "slow", "slowed", "sped", "reverb", "remix", "lofi", "live", "acoustic", "instrumental", "karaoke",
    "unplugged", "cover", "reprise", "mashup", "8d", "nightcore",
}


@dataclass
class Cover:
    source: str
    url: str = ""
    image: bytes | None = None
    album: str = ""


class AppleBusy(Exception):
    """Apple is limiting our searches, which is different from not having the song."""


def clean_track_title(raw_title: str) -> str:
    """Clean title formatting for search and studio metadata matching."""
    t = raw_title
    # Remove unclosed trailing brackets or parens from ellipsis truncation (e.g. "(Прем...")
    t = re.sub(r"[\(\[][^\)\]]*$", "", t)
    t = re.sub(r"\.{2,}", "", t)
    if "|" in t:
        parts = [p.strip() for p in t.split("|") if p.strip()]
        if parts:
            t = parts[0]
    t = re.sub(r"\(.*?\)", "", t)
    t = re.sub(r"\[.*?\]", "", t)
    buzzwords = [
        "official video", "video song", "music video", "lyric video", "lyrics",
        "audio song", "official audio", "full video song", "full song", "hd", "4k",
        "remastered", "premiere", "official", "video"
    ]
    for b in buzzwords:
        t = re.sub(r"\b" + re.escape(b) + r"\b", "", t, flags=re.IGNORECASE)
    # Strip channel handles like @SaiAbhyankkar -
    t = re.sub(r"^@[A-Za-z0-9_.-]+\s*[-–:]\s*", "", t)
    t = re.sub(r"\s+", " ", t).strip(" -_")
    return t or raw_title


# ── Matching ─────────────────────────────────────────────────────────────────
def _words(text: str) -> list[str]:
    text = unicodedata.normalize("NFKD", text.lower())
    return re.findall(r"\w+", "".join(c for c in text if not unicodedata.combining(c)))


def _norm(text: str) -> str:
    """Comparable form of a name, ignoring anything in brackets unless that is all there is."""
    return " ".join(_words(re.sub(r"[\(\[].*?[\)\]]", " ", text)) or _words(text))


class Song:
    """What we know about the song whose cover we want."""

    def __init__(self, title: str, artist: str, duration_ms: int = 0):
        self.duration_ms = duration_ms or 0
        clean = clean_track_title(title)
        self.clean = re.sub(r"\b(ft|feat|featuring)\b.*$", "", clean, flags=re.I).strip() or clean
        parts = [p for p in re.split(r"\s[-–]\s", self.clean) if p.strip()]
        self.names = {n for n in map(_norm, [self.clean, *parts]) if n}
        self.known = set(_words(f"{title} {artist}")) - _LABEL_WORDS
        self.versions = set(_words(title)) & _VERSION_WORDS
        self.artist = " ".join(w for w in _words(artist) if w not in _LABEL_WORDS and not w.isdigit())

    def score(self, title: str, artist: str, album: str = "", duration_ms: int = 0) -> float:
        """0 when this isn't provably the same song, otherwise higher is better."""
        name = _norm(title)
        match = max((SequenceMatcher(None, n, name).ratio() for n in self.names), default=0)
        if not name or match < MIN_TITLE_MATCH:
            return 0
        if set(_words(f"{title} {album}")) & _VERSION_WORDS != self.versions:
            return 0

        # The same title isn't enough, as many songs share one. Look for something else that agrees.
        title_words = set(name.split())
        extra = self.known - title_words
        artist_words = set(_words(artist)) - _LABEL_WORDS
        album_words = set(_words(album)) - title_words - _LABEL_WORDS - _ALBUM_WORDS
        same_artist = bool(artist_words) and len(artist_words & extra) / min(len(artist_words), 3) >= 0.5
        # Channel handles join the name together, as in "@SaiAbhyankkar"
        same_artist = same_artist or any("".join(_words(a)) in extra for a in re.split(r"[,&]", artist) if a.strip())
        same_album = bool(album_words) and len(album_words & extra) / len(album_words) >= 0.6
        same_length = bool(self.duration_ms and duration_ms) and abs(self.duration_ms - duration_ms) <= MAX_LENGTH_GAP_MS
        # Many songs share a one-word title, so a similar length could be chance
        if not (same_artist or same_album or (same_length and len(title_words) > 1)):
            return 0
        return match + same_artist + 0.5 * same_album + 0.5 * same_length


# ── 1. Apple Music ───────────────────────────────────────────────────────────
def _apple_search(term: str, country: str) -> list[dict]:
    params = {"term": term, "entity": "song", "limit": 15, "country": country}
    for wait in (3, 8, None):
        resp = requests.get("https://itunes.apple.com/search", params=params, timeout=8)
        if resp.status_code not in (403, 429):
            resp.raise_for_status()
            return resp.json().get("results", [])
        if wait:
            time.sleep(wait)
    raise AppleBusy()


def find_apple_cover(song: Song) -> Cover | None:
    terms = dict.fromkeys([f"{song.clean} {song.artist}".strip(), song.clean])
    for country in ("IN", "US"):
        for term in terms:
            best = max(
                _apple_search(term, country),
                key=lambda r: _apple_score(song, r),
                default=None,
            )
            if best and _apple_score(song, best) > 0:
                log.info("Apple cover: '%s' by %s", best.get("trackName"), best.get("artistName"))
                return Cover(
                    source="apple",
                    url=best["artworkUrl100"].replace("100x100bb", "1200x1200bb"),
                    album=best.get("collectionName") or "",
                )
    return None


def _apple_score(song: Song, result: dict) -> float:
    if not result.get("artworkUrl100"):
        return 0
    return song.score(
        result.get("trackName") or "",
        result.get("artistName") or "",
        result.get("collectionName") or "",
        result.get("trackTimeMillis") or 0,
    )


# ── 2 and 3. YouTube ─────────────────────────────────────────────────────────
def find_topic_video(song: Song, ydl_opts: dict) -> str | None:
    """Video id of the official audio, whose picture holds the real album art."""
    import yt_dlp

    with yt_dlp.YoutubeDL(ydl_opts) as ydl:
        info = ydl.extract_info(f"ytsearch10:{song.clean} {song.artist} topic", download=False)
    best_id, best_score = None, 0.0
    for entry in info.get("entries") or []:
        channel = (entry or {}).get("channel") or (entry or {}).get("uploader") or ""
        if not channel.endswith("- Topic"):
            continue
        score = song.score(entry.get("title") or "", channel, "", int((entry.get("duration") or 0) * 1000))
        if score > best_score:
            best_id, best_score = entry["id"], score
    return best_id


def youtube_square(video_id: str, is_topic: bool = False) -> bytes | None:
    """The video's picture as a square JPEG, or None if it has no usable picture."""
    from PIL import Image

    # Largest first. The last two contain black bars, which are trimmed off.
    for name in ("maxresdefault", "hq720", "sddefault", "hqdefault"):
        resp = requests.get(f"https://i.ytimg.com/vi/{video_id}/{name}.jpg", timeout=10)
        if resp.ok:
            picture = _trim_bars(Image.open(io.BytesIO(resp.content)).convert("RGB"))
            square = _middle_square(picture) if is_topic or _has_album_art(picture) else _on_blur(picture)
            out = io.BytesIO()
            square.save(out, "JPEG", quality=93)
            return out.getvalue()
    return None


def _trim_bars(im):
    """Remove black bars that are part of the picture."""
    box = im.convert("L").point(lambda v: 255 if v > 24 else 0).getbbox()
    if not box:
        return im
    left, top, right, bottom = box
    return im.crop(box) if right - left > im.width / 2 and bottom - top > im.height / 2 else im


def _has_album_art(im) -> bool:
    """True if the picture is square, or has sharp vertical edges where square art would end."""
    from PIL import ImageChops

    margin = (im.width - im.height) // 2
    if abs(margin) <= im.height * 0.03:
        return True
    if margin < 10:
        return False
    grey = im.convert("L")

    def edge_at(x: int) -> float:
        best = 0.0
        for dx in range(-3, 4):
            left = grey.crop((x + dx - 2, 0, x + dx - 1, im.height))
            right = grey.crop((x + dx + 1, 0, x + dx + 2, im.height))
            best = max(best, sum(ImageChops.difference(left, right).histogram()[15:]) / im.height)
        return best

    return min(edge_at(margin), edge_at(im.width - margin)) > 0.6


def _middle_square(im):
    from PIL import Image, ImageOps

    return ImageOps.fit(im, (COVER_SIZE, COVER_SIZE), Image.LANCZOS)


def _on_blur(im):
    """The whole picture on a darker, blurred copy of itself, so titles and faces aren't cut off."""
    from PIL import Image, ImageDraw, ImageEnhance, ImageFilter, ImageOps

    size = (COVER_SIZE, COVER_SIZE)
    back = _middle_square(im).resize((250, 250)).filter(ImageFilter.GaussianBlur(14)).resize(size, Image.BICUBIC)
    back = ImageEnhance.Brightness(ImageEnhance.Color(back).enhance(1.25)).enhance(0.55)
    front = ImageOps.contain(im, size, Image.LANCZOS)
    x, y = (COVER_SIZE - front.width) // 2, (COVER_SIZE - front.height) // 2

    shadow = Image.new("L", size, 0)
    ImageDraw.Draw(shadow).rectangle((x - 6, y - 6, x + front.width + 6, y + front.height + 10), fill=150)
    back.paste((0, 0, 0), mask=shadow.filter(ImageFilter.GaussianBlur(22)))
    back.paste(front, (x, y))
    return back


# ── All together ─────────────────────────────────────────────────────────────
def find_cover(
    title: str,
    artist: str,
    duration_ms: int = 0,
    video_id: str = "",
    ydl_opts: dict | None = None,
) -> Cover | None:
    """Best cover that is known to belong to this song, or None. Never raises."""
    song = Song(title, artist, duration_ms)

    try:
        cover = find_apple_cover(song)
        if cover:
            return cover
        log.info("Apple Music has no confirmed match for '%s - %s'", artist, title)
    except AppleBusy:
        log.warning("Apple Music is limiting searches, so '%s' gets a YouTube cover. Refresh it later.", title)
    except Exception as e:
        log.warning("Apple Music search failed for '%s': %s", title, e)

    try:
        topic_id = find_topic_video(song, ydl_opts or {"quiet": True, "extract_flat": True, "skip_download": True})
        image = youtube_square(topic_id, is_topic=True) if topic_id else None
        if image:
            log.info("Using album art from official audio video %s", topic_id)
            return Cover(source="topic", image=image)
    except Exception as e:
        log.warning("Official audio search failed for '%s': %s", title, e)

    try:
        image = youtube_square(video_id) if video_id else None
        if image:
            log.info("Using the song's own YouTube picture (%s)", video_id)
            return Cover(source="youtube", image=image)
    except Exception as e:
        log.warning("Could not make a cover from video %s: %s", video_id, e)
    return None
