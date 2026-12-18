from unittest.mock import patch

from fastapi.testclient import TestClient

from api import app
from errors import MissingApiKey, ProviderError, VideoUnavailable


client = TestClient(app)

LINK = {"url": "https://youtu.be/t-ttQuXhhZU"}

METADATA = "video_source.fetch_youtube_metadata"


def test_youtube():
    with patch(
        METADATA,
        return_value={"title": "Film testowy"}
    ) as fetch:
        response = client.post("/resolve", json=LINK)

    fetch.assert_called_once_with("t-ttQuXhhZU")

    assert response.status_code == 200

    assert response.json() == {
        "videos": [
            {
                "type": "youtube",
                "title": "Film testowy",
                "videoId": "t-ttQuXhhZU"
            }
        ]
    }


def test_invalid_url():
    response = client.post(
        "/resolve",
        json={"url": "abc"}
    )

    assert response.status_code == 400
    assert response.json()["detail"] == (
        "Niepoprawny link lub nieobsługiwany format filmu."
    )


def test_empty_url():
    response = client.post(
        "/resolve",
        json={"url": ""}
    )

    assert response.status_code == 422


def test_blocked_mp4():
    response = client.post(
        "/resolve",
        json={"url": "https://example.com/film.mp4"}
    )

    assert response.status_code == 403


def test_unavailable_video():
    with patch(
        METADATA,
        side_effect=VideoUnavailable("Film niedostępny")
    ):
        response = client.post("/resolve", json=LINK)

    assert response.status_code == 404
    assert response.json()["detail"] == "Film niedostępny"


def test_missing_key():
    with patch(
        METADATA,
        side_effect=MissingApiKey()
    ):
        response = client.post("/resolve", json=LINK)

    assert response.status_code == 503


def test_provider_error():
    with patch(
        METADATA,
        side_effect=ProviderError()
    ):
        response = client.post("/resolve", json=LINK)

    assert response.status_code == 502