from email.message import Message
from unittest.mock import MagicMock, Mock

import pytest

import metadata_provider
import video_source

VIDEO_ID = "t-ttQuXhhZU"


@pytest.fixture(autouse=True)
def offline(monkeypatch):
    monkeypatch.setattr(
        metadata_provider, "YoutubeDL", Mock(side_effect=AssertionError("HTTP"))
    )
    monkeypatch.setattr(
        video_source, "build_opener", Mock(side_effect=AssertionError("MP4"))
    )


@pytest.fixture
def api(monkeypatch):
    extract = Mock(
        return_value={"id": VIDEO_ID, "title": "Próba", "availability": "public"}
    )
    client = MagicMock()
    client.return_value.__enter__.return_value.extract_info = extract
    monkeypatch.setattr(metadata_provider, "YoutubeDL", client)
    return extract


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
