import re
from urllib.parse import parse_qs, urlsplit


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

    elif domain in {"youtube.com", "www.youtube.com", "m.youtube.com"}:

        if path != "/watch":
            return None

        params = parse_qs(parts.query, keep_blank_values=True)

        ids = params.get("v", [])

        if len(ids) != 1:
            return None

        video_id = ids[0]
    else:
        return None

    if not re.fullmatch(r"[A-Za-z0-9_-]{11}", video_id):
        return None

    return video_id


if __name__ == "__main__":

    link = input("Wklej link do filmu na YouTube: ")

    result = extract_youtube_id(link)

    if result is None:
        print("Nie rozpoznano linku do filmu.")
    else:
        print("ID filmu:", result)