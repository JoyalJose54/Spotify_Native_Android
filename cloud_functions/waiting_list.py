"""
Adds the songs that were saved in the app while this server was off.

The app writes each song to users/{uid}/songRequests in Firestore. This helper reads that list and
sends the songs, one at a time, to this server's own /ingest endpoint. Adding a song therefore works
exactly the same as from the app, and a problem in here can't affect it.

Only accounts that have used this server with the right key are read, so that nobody else can use the
list to get around the key. The app sends its account with every request, and they are remembered here.
"""

from __future__ import annotations

import json
import logging
import re
import threading
import time
from pathlib import Path

import requests

log = logging.getLogger("waiting_list")

COLLECTION = "songRequests"
MAX_TRIES = 3
CHECK_EVERY = 30          # seconds between looks at the list
RETRY_AFTER = 10 * 60     # seconds before a song that failed is tried again
INGEST_TIMEOUT = 20 * 60  # a slow download must not be started a second time

# Our own connection problems, which are not the song's fault
_OFFLINE_SIGNS = ("getaddrinfo", "failed to resolve", "name resolution", "network is unreachable",
                  "max retries exceeded", "failed to establish a new connection")


USERS_FILE = Path(__file__).with_name("waiting_list_users.json")
MAX_USERS = 5  # reinstalling the app can make a new account, so old ones drop out
_users_lock = threading.Lock()


def known_users() -> list[str]:
    """Accounts that used the right server key, latest first."""
    try:
        users = json.loads(USERS_FILE.read_text(encoding="utf-8"))
        return [u for u in users if isinstance(u, str)]
    except (OSError, ValueError, TypeError):
        return []


def remember_user(uid: str) -> None:
    """Call only for requests with the right server key."""
    if not re.fullmatch(r"[A-Za-z0-9_-]{10,128}", uid or ""):
        return
    with _users_lock:
        users = known_users()
        if users[:1] == [uid]:
            return
        temp = USERS_FILE.with_suffix(".tmp")
        temp.write_text(json.dumps([uid, *(u for u in users if u != uid)][:MAX_USERS]), encoding="utf-8")
        temp.replace(USERS_FILE)


class ServerNotReady(Exception):
    """The server or the internet connection isn't available, so the song keeps its tries."""


def _short_reason(error: str) -> str:
    """Download errors contain pages of logs; keep what helps the user."""
    low = error.lower()
    if "video is not available" in low or "video unavailable" in low or "private video" in low:
        return "YouTube doesn't allow this video to be downloaded"
    if "sign in to confirm your age" in low:
        return "This video is age-restricted on YouTube"
    if "could not be found" in low:
        return "Not found on YouTube"
    if "failed to download" in low:
        return "Couldn't download it from YouTube"
    return error.strip()[:150] or "Unknown error"


class WaitingList:
    def __init__(self, db, server_url: str, api_key: str):
        self.db = db
        self.server_url = server_url.rstrip("/")
        self.headers = {"X-Api-Key": api_key}
        self._not_before: dict[str, float] = {}  # request path -> when it may be tried again

    def _requests_with_status(self, uid: str, status: str) -> list:
        return list(self.db.collection("users").document(uid).collection(COLLECTION)
                    .where("status", "==", status).get())

    @staticmethod
    def _save(ref, **fields) -> bool:
        """False if the user removed the song from the list meanwhile."""
        from google.api_core.exceptions import NotFound
        try:
            ref.update({**fields, "updatedAt": time.time()})
            return True
        except NotFound:
            return False

    # ── Steps ────────────────────────────────────────────────────────────────

    def recover_interrupted(self) -> None:
        """Songs still marked as being added were cut off when the server last stopped."""
        for uid in known_users():
            for snap in self._requests_with_status(uid, "adding"):
                self._save(snap.reference, status="waiting", message="")

    def run_once(self) -> int:
        """Adds every song that is waiting. Returns how many were handled."""
        waiting = [s for uid in known_users() for s in self._requests_with_status(uid, "waiting")]
        waiting.sort(key=lambda s: (s.to_dict() or {}).get("createdAt") or 0)
        handled = 0
        for snap in waiting:
            if self._not_before.get(snap.reference.path, 0) > time.time():
                continue
            self._add(snap)
            handled += 1
        return handled

    def _add(self, snap) -> None:
        ref, item = snap.reference, snap.to_dict() or {}
        # "Try again" in the app sets this back to 0
        tries = int(item.get("attempts") or 0) + 1
        if not self._save(ref, status="adding", message="", attempts=tries):
            return
        name = item.get("title") or item.get("videoId") or "?"
        log.info("Waiting list: adding '%s' (try %d)", name, tries)
        try:
            result = self._ingest(self._complete(item))
        except (ServerNotReady, requests.ConnectionError) as e:
            log.warning("Waiting list: no connection, will try '%s' again: %s", name, str(e)[:200])
            self._not_before[ref.path] = time.time() + 60
            self._save(ref, status="waiting", attempts=tries - 1, message="")
            return
        except Exception as e:
            log.warning("Waiting list: '%s' failed: %s", name, str(e)[:300])
            reason = _short_reason(str(e))
            if tries >= MAX_TRIES:
                self._save(ref, status="failed", message=reason)
            else:
                self._not_before[ref.path] = time.time() + RETRY_AFTER
                self._save(ref, status="waiting", message=f"{reason}. Will try again.")
            return

        self._not_before.pop(ref.path, None)
        duplicate = result.get("status") == "duplicate"
        self._save(ref, status="duplicate" if duplicate else "added", message="",
                   trackId=result.get("track_id", ""))
        log.info("Waiting list: '%s' %s", name, "was already in the library" if duplicate else "added")

    def _complete(self, item: dict) -> dict:
        """Finds the video of a song saved by name, and the title of a link saved without internet."""
        video_id = (item.get("videoId") or "").strip()
        title = (item.get("title") or "").strip()
        artist = (item.get("artist") or "").strip()
        song = {"video_id": video_id, "title": title, "artist": artist,
                "thumbnail_url": item.get("thumbnailUrl") or "",
                "playlist_id": item.get("playlistId") or ""}

        if not video_id:
            if not title:
                raise ValueError("The song has no name")
            found = self._search(f"{title} {artist}".strip())
            if not found:
                raise ValueError("Song could not be found on YouTube")
            best = found[0]
            song.update(video_id=best["video_id"], title=best["title"], artist=best["artist"],
                        thumbnail_url=best["thumbnail_url"], duration_sec=best.get("duration_sec") or 0)
            return song

        song["thumbnail_url"] = song["thumbnail_url"] or f"https://i.ytimg.com/vi/{video_id}/mqdefault.jpg"
        if not title:
            res = requests.get("https://www.youtube.com/oembed", timeout=30, params={
                "url": f"https://www.youtube.com/watch?v={video_id}", "format": "json"})
            if res.ok:
                info = res.json()
                song.update(title=info.get("title") or "",
                            artist=(info.get("author_name") or "").removesuffix(" - Topic"))
            else:
                # Refused for videos that can't be shown on other sites, which may still download
                same = [r for r in self._search(video_id) if r["video_id"] == video_id]
                if not same:
                    raise ValueError("Video unavailable")
                song.update(title=same[0]["title"], artist=same[0]["artist"],
                            duration_sec=same[0].get("duration_sec") or 0)
        return song

    def _search(self, query: str) -> list[dict]:
        res = requests.get(f"{self.server_url}/search", params={"q": query}, headers=self.headers, timeout=120)
        return self._answer(res).get("results") or []

    def _ingest(self, song: dict) -> dict:
        res = requests.post(f"{self.server_url}/ingest", json=song, headers=self.headers,
                            timeout=(10, INGEST_TIMEOUT))
        return self._answer(res)

    @staticmethod
    def _answer(res) -> dict:
        try:
            body = res.json()
        except ValueError:
            body = {}
        if res.ok:
            return body
        error = str(body.get("error") or f"HTTP {res.status_code}")
        if any(sign in error.lower() for sign in _OFFLINE_SIGNS):
            raise ServerNotReady(error)
        raise RuntimeError(error)

    # ── Loop ─────────────────────────────────────────────────────────────────

    def run_forever(self) -> None:
        time.sleep(5)  # let the server start first
        recovered = False
        while True:
            try:
                if not recovered:
                    self.recover_interrupted()
                    recovered = True
                self.run_once()
            except Exception as e:
                # Mostly no internet right after the laptop wakes up
                log.warning("Waiting list: couldn't read the list, will try again: %s", str(e)[:200])
            time.sleep(CHECK_EVERY)


def start(db, port: int, api_key: str) -> bool:
    """Starts the helper in the background."""
    if not db or not api_key:
        log.info("Waiting list is off: Firebase or INGEST_API_KEY is not set up")
        return False
    worker = WaitingList(db, f"http://127.0.0.1:{port}", api_key)
    threading.Thread(target=worker.run_forever, name="WaitingList", daemon=True).start()
    log.info("Waiting list is on")
    return True
