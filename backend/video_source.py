import hashlib
import re
from http.client import HTTPException
from ipaddress import ip_address
from urllib.error import HTTPError, URLError
from urllib.parse import quote, unquote, urlsplit, urlunsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener

from models import Video
from youtube import extract_youtube_id, fetch_youtube_metadata
from errors import BlockedMp4, ProviderError, VideoUnavailable


def validate_url(raw_url: str) -> str:
    url = raw_url.strip()

    if not url or re.search(r"[\s\\\x00-\x1f\x7f]|%(?![0-9a-fA-F]{2})", url):
        raise ValueError(
            "Podaj poprawny adres bez spacji. Spację w nazwie zapisz jako %20."
        )

    try:
        parts = urlsplit(url)
        host = parts.hostname
        port = parts.port
    except ValueError as exc:
        raise ValueError("Niepoprawny host lub port.") from exc

    if parts.scheme not in ("http", "https") or not host:
        raise ValueError(
            "Adres musi zaczynać się od http:// lub https:// i zawierać host."
        )

    if parts.username is not None or port == 0 or parts.netloc.endswith(":"):
        raise ValueError("Sprawdź port i usuń dane logowania z adresu.")

    try:
        ip_address(host)
    except ValueError:
        try:
            host = host.rstrip(".").encode("idna").decode("ascii")
        except UnicodeError as exc:
            raise ValueError("Niepoprawna nazwa domeny.") from exc

        label = r"[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?"

        if (
            len(host) > 253
            or re.fullmatch(r"[0-9.]+", host)
            or not all(re.fullmatch(label, s, re.IGNORECASE) for s in host.split("."))
        ):
            raise ValueError("Niepoprawna nazwa domeny.")

    return url


def detect_source(url: str) -> str:
    parts = urlsplit(validate_url(url))
    host = parts.hostname.rstrip(".")
    for domain in ("youtube.com", "youtu.be", "youtube-nocookie.com"):
        if host == domain or host.endswith("." + domain):
            return "youtube"
    return "direct_mp4" if parts.path.lower().endswith(".mp4") else "unsupported"


class WebRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        require_https(newurl)
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def _request_url(url: str) -> str:
    parts = urlsplit(url)

    host = parts.hostname.encode("idna").decode("ascii")

    if ":" in host:
        host = f"[{host}]"

    if parts.port:
        host += f":{parts.port}"

    safe = "/!$&'()*+,;=:@%-._~"

    return urlunsplit(
        (
            parts.scheme,
            host,
            quote(parts.path, safe=safe),
            quote(parts.query, safe=safe + "?"),
            "",
        )
    )


def _file_size(response) -> int | None:
    if response.status == 206:
        value = response.headers.get("Content-Range", "").partition("/")[2]
    else:
        value = response.headers.get("Content-Length", "")

    if re.fullmatch(r"[0-9]{1,20}", value):
        return int(value)

    return None


def _check_mp4(data: bytes) -> None:
    if len(data) < 16 or data[4:8] != b"ftyp":
        raise ValueError("Brak nagłówka MP4. Sprawdź, czy link prowadzi do pliku.")

    box_size = int.from_bytes(data[:4], "big")

    brands = [data[8:12]] + [
        data[i : i + 4] for i in range(16, min(box_size, len(data)), 4)
    ]

    supported_brands = (b"iso", b"mp4", b"avc1", b"M4V ", b"dash", b"MSNV")

    if box_size < 16 or not any(brand.startswith(supported_brands) for brand in brands):
        raise ValueError("Nie rozpoznano obsługiwanego typu MP4.")


def require_https(url: str) -> str:
    url = validate_url(url)
    if urlsplit(url).scheme != "https":
        raise ValueError("Android wymaga adresu MP4 z HTTPS.")
    return url


def resolve_mp4(url: str) -> Video:
    url = url.strip()
    if detect_source(url) != "direct_mp4":
        raise ValueError("Oczekiwano bezpośredniego adresu pliku .mp4.")

    return _load_mp4(url)


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def _load_mp4(
    url: str,
    *,
    mp4_hosts: frozenset[str] | None = None,
) -> Video:
    address = _request_url(require_https(url))

    if mp4_hosts is None:
        opener = build_opener(WebRedirect())

    else:
        parts = urlsplit(address)

        if (
            parts.hostname not in mp4_hosts
            or parts.port not in (None, 443)
        ):
            raise BlockedMp4(
                "Ten serwer lub port MP4 nie jest dozwolony."
            )

        opener = build_opener(NoRedirect())
    try:
        try:
            request = Request(address, headers={"Range": "bytes=0-511"})
            response = opener.open(request, timeout=10)
        except HTTPError as exc:
            if exc.code not in (400, 416):
                raise
            exc.close()
            response = opener.open(address, timeout=10)

        with response:
            if response.status not in (200, 206):
                raise ValueError(f"Serwer nie zwrócił filmu (HTTP {response.status}).")

            mime = (
                response.headers.get_content_type()
                if "Content-Type" in response.headers
                else None
            )

            if mime not in (
                None,
                "video/mp4",
                "application/mp4",
                "application/octet-stream",
            ):
                raise ValueError(f"Serwer zwrócił {mime} zamiast pliku MP4.")

            size = _file_size(response)
            _check_mp4(response.read(512))
    except HTTPError as exc:
        exc.close()

        if 300 <= exc.code < 400 and mp4_hosts is not None:
            raise BlockedMp4(
                "Podaj link MP4 bez przekierowań."
            ) from exc

        if exc.code in (403, 404, 410):
            raise VideoUnavailable(
                f"Film niedostępny (HTTP {exc.code})."
            ) from exc

        raise ProviderError(
            f"Błąd serwera MP4 (HTTP {exc.code})."
        ) from exc

    except (URLError, OSError, HTTPException) as exc:
        raise ProviderError(
            "Nie udało się pobrać filmu. Sprawdź połączenie i adres."
        ) from exc

    filename = unquote(urlsplit(url).path.rsplit("/", 1)[-1])
    video_id = hashlib.sha256(address.encode("utf-8")).hexdigest()
    title = filename[:-4].strip() or "Film bez tytułu"

    return Video(
        source_type="direct_mp4",
        video_id=video_id,
        title=title,
        original_url=url,
        playback_url=address,
        content_type=mime,
        size_bytes=size,
    )


def resolve_video(
    raw_url: str,
    *,
    mp4_hosts: frozenset[str] | None = None,
) -> Video:
    """Rozpoznaj link do YouTube lub MP4 i zwróć dane filmu."""
    url = raw_url.strip()
    if "://" not in url and extract_youtube_id(url):
        url = "https://" + url
    source = detect_source(url)
    if source == "direct_mp4":
        return _load_mp4(url, mp4_hosts=mp4_hosts)
    if source != "youtube":
        raise ValueError(
            "Podaj link do filmu YouTube lub bezpośredni adres HTTPS do MP4."
        )

    video_id = extract_youtube_id(url)
    if video_id is None:
        raise ValueError("Podaj link do jednego filmu. Playlisty nie są obsługiwane.")
    metadata = fetch_youtube_metadata(video_id)
    return Video(
        original_url=url,
        source_type="youtube",
        video_id=video_id,
        title=metadata["title"],
    )
