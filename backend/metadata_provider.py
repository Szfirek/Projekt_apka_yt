import logging
from collections.abc import Mapping
from math import isfinite
from urllib.parse import urlsplit

from yt_dlp import YoutubeDL
from yt_dlp.utils import DownloadError, ExtractorError

from errors import ProviderError, UnsupportedVideo, VideoUnavailable

_logger = logging.getLogger("kadr.ytdlp")
_logger.addHandler(logging.NullHandler())
_logger.propagate = False


def _text(value) -> str | None:
    if isinstance(value, str):
        return value.strip() or None
    return None


def _thumbnail(value) -> str | None:
    url = _text(value)
    if not url:
        return None
    try:
        parts = urlsplit(url)
        if (
            parts.scheme == "https"
            and parts.hostname
            and parts.hostname.endswith(".ytimg.com")
        ):
            return url
    except ValueError:
        pass
    return None


def read_metadata(video_id: str) -> dict:
    options = {
        "quiet": True,
        "logger": _logger,
        "noplaylist": True,
        "skip_download": True,
        "ignore_no_formats_error": True,
        "cachedir": False,
        "socket_timeout": 8,
        "retries": 1,
        "extractor_retries": 1,
        "extractor_args": {"youtube": {"skip": ["dash", "hls", "translated_subs"]}},
    }
    try:
        with YoutubeDL(options) as client:
            info = client.extract_info(
                f"https://www.youtube.com/watch?v={video_id}", download=False
            )
    except DownloadError as exc:
        cause = exc.exc_info[1] if exc.exc_info else None
        if isinstance(cause, ExtractorError) and cause.expected and not cause.cause:
            raise VideoUnavailable(
                "Film jest niedostępny lub wymaga logowania."
            ) from None
        raise ProviderError("Nie udało się pobrać danych filmu.") from None
    except (OSError, ExtractorError):
        raise ProviderError("Błąd połączenia z YouTube.") from None

    if not isinstance(info, Mapping) or info.get("id") != video_id:
        raise ProviderError("Niepoprawna odpowiedź YouTube.")
    if (
        info.get("_type", "video") != "video"
        or info.get("is_live")
        or info.get("live_status") in {"is_live", "is_upcoming", "post_live"}
    ):
        raise UnsupportedVideo("Transmisje i zaplanowane premiery są nieobsługiwane.")
    if info.get("availability") not in (None, "public", "unlisted"):
        raise VideoUnavailable("Film nie jest publicznie dostępny.")
    title = _text(info.get("title"))
    if not title:
        raise ProviderError("Brak tytułu filmu.")
    seconds = info.get("duration")
    if type(seconds) not in (int, float) or not isfinite(seconds) or seconds <= 0:
        if info.get("availability") is None:
            raise ProviderError("YouTube nie potwierdził dostępności filmu.")
        seconds = None
    return {
        "video_id": video_id,
        "title": title,
        "channel": _text(info.get("channel")) or _text(info.get("uploader")),
        "thumbnail": _thumbnail(info.get("thumbnail")),
        "duration_seconds": int(seconds) if seconds else None,
    }
