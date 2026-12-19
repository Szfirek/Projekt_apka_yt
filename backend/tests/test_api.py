from unittest.mock import patch

from fastapi.testclient import TestClient

from api import create_app
from config import Settings
from errors import ProviderError, VideoUnavailable

client = TestClient(create_app(Settings()))

LINK = {"url": "https://youtu.be/t-ttQuXhhZU"}

METADATA = "video_source.fetch_youtube_metadata"


def test_youtube():
    with patch(METADATA, return_value={"title": "Film testowy"}) as fetch:
        response = client.post("/resolve", json=LINK)

    fetch.assert_called_once_with("t-ttQuXhhZU")

    assert response.status_code == 200

    assert response.json() == {
        "videos": [
            {"type": "youtube", "title": "Film testowy", "videoId": "t-ttQuXhhZU"}
        ]
    }


def test_invalid_url():
    response = client.post("/resolve", json={"url": "abc"})

    assert response.status_code == 400
    assert response.json()["detail"] == (
        "Niepoprawny link lub nieobsługiwany format filmu."
    )


def test_empty_url():
    response = client.post("/resolve", json={"url": ""})

    assert response.status_code == 422


def test_blocked_mp4():
    response = client.post("/resolve", json={"url": "https://example.com/film.mp4"})

    assert response.status_code == 403


def test_unavailable_video():
    with patch(METADATA, side_effect=VideoUnavailable("Film niedostępny")):
        response = client.post("/resolve", json=LINK)

    assert response.status_code == 404
    assert response.json()["detail"] == "Film niedostępny"


def test_video_info(api):
    api.return_value.update(
        channel="Kanał",
        duration=125,
        thumbnail="https://i.ytimg.com/vi/test/mqdefault.jpg",
    )
    assert client.post("/resolve", json=LINK).json()["videos"][0] == {
        "type": "youtube",
        "videoId": "t-ttQuXhhZU",
        "title": "Próba",
        "author": "Kanał",
        "durationSeconds": 125,
        "thumbnailUrl": "https://i.ytimg.com/vi/test/mqdefault.jpg",
    }


def test_provider_error():
    with patch(METADATA, side_effect=ProviderError()):
        response = client.post("/resolve", json=LINK)

    assert response.status_code == 502


def test_partial_metadata_after_rate_limit(api):
    api.return_value.update(availability=None, duration=None, formats=[])
    assert client.post("/resolve", json=LINK).status_code == 502
