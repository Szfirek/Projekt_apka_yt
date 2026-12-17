from email.message import Message
from unittest.mock import MagicMock, Mock

import pytest
import video_source
import youtube

VIDEO_ID = "t-ttQuXhhZU"


@pytest.fixture(autouse=True)
def offline(monkeypatch):
    # Testy nie mogą używać prywatnego .env ani wykonywać zapytań do internetu.
    monkeypatch.setattr(youtube, "load_dotenv", lambda path: None)
    monkeypatch.setenv("YOUTUBE_API_KEY", "test-key")
    monkeypatch.setattr(
        youtube.requests, "get", Mock(side_effect=AssertionError("HTTP"))
    )
    monkeypatch.setattr(
        video_source, "build_opener", Mock(side_effect=AssertionError("MP4"))
    )


@pytest.fixture
def api(monkeypatch):
    video = {
        "id": VIDEO_ID,
        "snippet": {"title": "Próba", "liveBroadcastContent": "none"},
        "status": {"embeddable": True},
        "contentDetails": {"duration": "PT1M"},
    }
    response = Mock(status_code=200)
    response.json.return_value = {"items": [video]}
    get = Mock(return_value=response)
    monkeypatch.setattr(youtube.requests, "get", get)
    return get


@pytest.fixture
def mp4(monkeypatch):
    response = MagicMock(status=206)
    response.__enter__.return_value = response
    response.headers = Message()
    response.headers["Content-Type"] = "video/mp4"
    response.headers["Content-Range"] = "bytes 0-511/98765"
    response.read.return_value = b"\x00\x00\x00\x14ftypisom\x00\x00\x00\x00mp42"
    opener = Mock()
    opener.open.return_value = response
    monkeypatch.setattr(video_source, "build_opener", Mock(return_value=opener))
    return opener.open
