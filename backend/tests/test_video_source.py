from urllib.error import HTTPError, URLError

import pytest

from video_source import WebRedirect, detect_source, resolve_video, validate_url

MP4 = "https://example.org/M%C3%B3j%20film.mp4"


@pytest.mark.parametrize(
    ("url", "source"),
    [
        (MP4, "direct_mp4"),
        ("https://example.org/x.MP4?token=abc#t=23", "direct_mp4"),
        ("https://youtu.be/t-ttQuXhhZU", "youtube"),
        ("https://youtube.com/watch?v=t-ttQuXhhZU", "youtube"),
        ("https://youtube.com.example.org/watch?v=t-ttQuXhhZU", "unsupported"),
        ("https://example.org/page?src=movie.mp4", "unsupported"),
    ],
)
def test_detect_source(url, source):
    assert detect_source(url) == source


@pytest.mark.parametrize(
    "url",
    [
        "",
        "ftp://example.org/movie.mp4",
        "https://a:b@example.org/v.mp4",
        "https://example.org:65536/v.mp4",
        "https://example.org/a b.mp4",
        "https://example.org/a%2.mp4",
        "https://[bad",
        "https://-bad.com/a.mp4",
    ],
)
def test_invalid_url(url):
    with pytest.raises(ValueError):
        validate_url(url)


@pytest.mark.parametrize(
    "url",
    [
        "https://www.youtube.com/playlist?list=PLabc",
        "https://youtube.com/watch?list=PLabc",
        "https://youtube.com/watch?v=abc",
        "https://example.org/index.html",
        "http://example.org/file.mp4",
    ],
)
def test_rejects_unplayable_urls_before_network(url):
    with pytest.raises(ValueError):
        resolve_video(url)


def test_partial_mp4(mp4):
    video = resolve_video(MP4)
    assert video.title == "Mój film"
    assert video.size_bytes == 98765
    assert video.content_type == "video/mp4"
    assert video.playback_url == MP4
    request = mp4.call_args.args[0]
    assert request.get_header("Range") == "bytes=0-511"
    mp4.return_value.read.assert_called_once_with(512)


@pytest.mark.parametrize("code", [400, 416])
def test_retries_without_range(mp4, code):
    response = mp4.return_value
    response.status = 200
    response.headers["Content-Length"] = "1234"
    mp4.side_effect = [HTTPError(MP4, code, "Range", {}, None), response]
    assert resolve_video(MP4).size_bytes == 1234
    assert mp4.call_args.args[0] == MP4


@pytest.mark.parametrize("code", [403, 404, 410])
def test_unavailable_mp4(mp4, code):
    mp4.side_effect = HTTPError(MP4, code, "HTTP", {}, None)
    with pytest.raises(ValueError, match=str(code)):
        resolve_video(MP4)
    mp4.assert_called_once()


def test_network_error(mp4):
    mp4.side_effect = URLError("unreachable")
    with pytest.raises(ValueError, match="połączenie"):
        resolve_video(MP4)


def test_html_instead_of_mp4(mp4):
    mp4.return_value.headers.replace_header("Content-Type", "text/html")
    with pytest.raises(ValueError, match="text/html"):
        resolve_video(MP4)


def test_invalid_mp4_bytes(mp4):
    mp4.return_value.read.return_value = b"fake"
    with pytest.raises(ValueError, match="nagłówka"):
        resolve_video(MP4)


def test_no_http_redirect():
    with pytest.raises(ValueError, match="HTTPS"):
        WebRedirect().redirect_request(
            None, None, 302, "", {}, "http://example.org/clip.mp4"
        )


def test_blank_mp4_name_still_has_display_title(mp4):
    assert resolve_video("https://example.org/%20.mp4").title == "Film bez tytułu"


def test_reject_mp4_without_https_before_network():
    from video_source import resolve_mp4

    with pytest.raises(ValueError, match="HTTPS"):
        resolve_mp4("http://example.org/clip.mp4")
