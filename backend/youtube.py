"""Rozpoznawanie linków działa offline. Do metadanych potrzebny jest YouTube Data API."""

import os
import re
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

import requests
from dotenv import load_dotenv
from fastapi import HTTPException

from errors import MissingApiKey, ProviderError, VideoUnavailable

VIDEO_ID = re.compile(r"[A-Za-z0-9_-]{11}")
API_URL = "https://youtube.googleapis.com/youtube/v3/videos"


def extract_youtube_id(url: str) -> str | None:
    if not isinstance(url, str):
        return None
    url = url.strip()
    if not url or not url.isprintable() or " " in url:
        return None
    if not url.lower().startswith(("http://", "https://")):
        url = "https://" + url
    try:
        parts = urlsplit(url)
    except ValueError:
        return None

    domain = parts.netloc.lower()
    path = parts.path.removesuffix("/")
    if domain == "youtu.be":
        video_id = path.removeprefix("/")
    elif (
        domain in {"youtube.com", "www.youtube.com", "m.youtube.com"}
        and path == "/watch"
    ):
        # Link do konkretnego filmu może zawierać dodatkowe parametry listy.
        ids = parse_qs(parts.query, keep_blank_values=True).get("v", [])
        if len(ids) != 1:
            return None
        video_id = ids[0]
    else:
        return None
    return video_id if VIDEO_ID.fullmatch(video_id) else None


def fetch_youtube_metadata(video_id: str) -> dict:
    """Pobiera metadane filmu z YouTube Data API."""

    if not isinstance(video_id, str) or not VIDEO_ID.fullmatch(video_id):
        raise ValueError("Niepoprawny identyfikator filmu YouTube.")

    load_dotenv(Path(__file__).with_name(".env"))
    key = os.getenv("YOUTUBE_API_KEY", "").strip()

    if not key:
        raise MissingApiKey(
            "Ustaw YOUTUBE_API_KEY w backend/.env lub w środowisku."
        )


    try:
        response = requests.get(
            API_URL,
            params={
                "id": video_id,
                "part": "snippet,contentDetails,status",
            },
            headers={"X-Goog-Api-Key": key},
            timeout=15,
            allow_redirects=False,
        )

    except requests.RequestException:
        raise ProviderError(
            "Nie udało się połączyć z YouTube Data API."
        ) from None

    
    if response.status_code == 404:
        raise VideoUnavailable(
            "Film jest niedostępny lub nie istnieje."
        )

    if response.status_code != 200:
        raise ProviderError(
            f"YouTube Data API zwróciło błąd HTTP {response.status_code}."
        )

    
    try:
        items = response.json()["items"]

        if not isinstance(items, list):
            raise ProviderError(
                "Niepoprawna odpowiedź YouTube Data API."
            )

        if not items:
            raise VideoUnavailable(
                "Film jest niedostępny, prywatny lub nie istnieje."
            )

        item = items[0]
        snippet = item["snippet"]
        title = snippet["title"]

        
        if (
            item["id"] != video_id
            or not isinstance(title, str)
            or not title.strip()
        ):
            raise ProviderError(
                "Otrzymano nieprawidłowe dane filmu."
            )

        
        if snippet["liveBroadcastContent"] != "none":
            raise ValueError(
                "Transmisje na żywo i nadchodzące premiery są nieobsługiwane."
            )

        
        if item["status"]["embeddable"] is not True:
            raise VideoUnavailable(
                "Właściciel filmu wyłączył osadzanie."
            )

        
        return {
            "video_id": video_id,
            "title": title.strip(),
            "channel": snippet.get("channelTitle"),
            "thumbnail": snippet.get("thumbnails", {})
                                .get("default", {})
                                .get("url"),
            "duration_iso8601": item.get("contentDetails", {})
                                    .get("duration"),
            "embeddable": True,
        }

    except (
        requests.exceptions.JSONDecodeError,
        KeyError,
        TypeError,
        AttributeError,
    ):
        raise ProviderError(
            "Niepoprawna odpowiedź YouTube Data API."
        ) from None


if __name__ == "__main__":
    result = extract_youtube_id(input("Wklej link do filmu na YouTube: "))
    print(f"ID filmu: {result}" if result else "Nie rozpoznano linku do filmu.")
