import re
from urllib.parse import parse_qs, urlsplit

from metadata_provider import read_metadata

VIDEO_ID = re.compile(r"[A-Za-z0-9_-]{11}")


def extract_youtube_id(url: str) -> str | None:
    if not isinstance(url, str):
        return None
    url = url.strip()
    if not url or not url.isprintable() or re.search(r"\s|%(?![0-9a-fA-F]{2})", url):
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
    if not isinstance(video_id, str) or not VIDEO_ID.fullmatch(video_id):
        raise ValueError("Niepoprawny identyfikator filmu YouTube.")
    return read_metadata(video_id)


if __name__ == "__main__":
    result = extract_youtube_id(input("Wklej link do filmu na YouTube: "))
    print(f"ID filmu: {result}" if result else "Nie rozpoznano linku do filmu.")
