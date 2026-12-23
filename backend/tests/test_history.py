from time import time
from unittest.mock import patch

import pytest
from fastapi.testclient import TestClient
from sqlalchemy.exc import OperationalError

from api import create_app
from config import Settings
from setup_env import configure

NOW = int(time() * 1000)
TOKEN = "test-token-" * 4
AUTH = {"Authorization": f"Bearer {TOKEN}"}
VIDEO = {
    "videoId": "t-ttQuXhhZU",
    "title": "Próba",
    "positionMs": 9123,
    "watchedAtMs": NOW,
}


@pytest.fixture
def settings(tmp_path):
    return Settings(token=TOKEN, database=f"sqlite:///{tmp_path}/history.sqlite3")


@pytest.fixture
def client(settings):
    with TestClient(create_app(settings)) as test_client:
        yield test_client


def save(client, *items):
    return client.post("/history", json={"items": list(items)}, headers=AUTH)


def test_health_and_authorization(client, api):
    assert client.get("/health").json() == {"status": "ok"}
    assert client.get("/history").status_code == 401
    assert client.post("/history", json={"items": [VIDEO]}).status_code == 401
    assert (
        client.get("/history", headers={"Authorization": "Bearer bad"}).status_code
        == 401
    )
    body = {"url": "https://youtu.be/t-ttQuXhhZU"}
    assert client.post("/resolve", json=body).status_code == 401
    api.assert_not_called()
    assert client.post("/resolve", json=body, headers=AUTH).status_code == 200
    assert client.get("/history", headers=AUTH).json() == {"items": []}


def test_missing_token_disables_history():
    with TestClient(create_app(Settings())) as client:
        assert client.get("/history", headers=AUTH).status_code == 503
        assert save(client, VIDEO).status_code == 503


def test_idempotent_updates_after_reconnect(settings):
    newer = dict(VIDEO, positionMs=1500, watchedAtMs=NOW + 100)
    other = dict(VIDEO, videoId="Ab_12-cDe34", watchedAtMs=NOW + 50)
    with TestClient(create_app(settings)) as client:
        assert save(client, VIDEO).status_code == 200
        assert save(client, newer, other).json()["items"] == [newer, other]
        assert save(client, newer).json()["items"] == [newer, other]
        assert save(client, VIDEO).json()["items"] == [newer, other]
    with TestClient(create_app(settings)) as client:
        assert client.get("/history", headers=AUTH).json()["items"] == [newer, other]


@pytest.mark.parametrize(
    "changes",
    [
        {"title": ""},
        {"videoId": "bad"},
        {"positionMs": -1},
        {"watchedAtMs": NOW + 1000000},
        {"url": "private"},
        {"positionMs": "23"},
    ],
)
def test_invalid_item_is_not_persisted(client, changes):
    assert save(client, dict(VIDEO, **changes)).status_code == 422
    assert client.get("/history", headers=AUTH).json() == {"items": []}


def test_batch_validation(client):
    assert save(client, VIDEO, VIDEO).status_code == 422
    assert save(client).status_code == 422
    assert (
        save(client, *(dict(VIDEO, videoId=f"{i:011d}") for i in range(51))).status_code
        == 422
    )


def test_db_failure_does_not_break_resolve(client, api):
    with patch.object(
        client.app.state.history,
        "recent",
        side_effect=OperationalError("", {}, Exception()),
    ):
        assert save(client, VIDEO).status_code == 503
        assert (
            client.post(
                "/resolve", headers=AUTH, json={"url": "youtu.be/t-ttQuXhhZU"}
            ).status_code
            == 200
        )


def test_setup_preserves_settings(tmp_path):
    path = tmp_path / ".env"
    path.write_text("KADR_API_TOKEN=\nKADR_MP4_HOSTS=example.org\n", encoding="utf-8")
    configure(path)
    first = path.read_text(encoding="utf-8")
    configure(path)
    assert path.read_text(encoding="utf-8") == first
    assert "KADR_MP4_HOSTS=example.org" in first
    assert first.count("POSTGRES_PASSWORD=") == first.count("KADR_API_TOKEN=") == 1



def test_clear_history(client):
    old = dict(VIDEO, watchedAtMs=NOW - 1000)
    other = dict(old, videoId="Ab_12-cDe34")

    assert save(client, old, other).status_code == 200

    assert client.delete("/history").status_code == 401

    assert len(
        client.get("/history", headers=AUTH).json()["items"]
    ) == 2

    response = client.delete("/history", headers=AUTH)

    assert response.status_code == 200
    assert response.json() == {"items": []}

    assert client.get(
        "/history", headers=AUTH
    ).json() == {"items": []}

    assert save(client, old, other).json() == {"items": []}

    new = dict(
        VIDEO,
        watchedAtMs=int(time() * 1000) + 100
    )

    assert save(client, new).json() == {"items": [new]}