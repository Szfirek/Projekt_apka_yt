import pytest
import requests
from video_source import resolve_video
from youtube import API_URL, fetch_youtube_metadata

VIDEO_ID = "t-ttQuXhhZU"
LINK = "https://youtu.be/" + VIDEO_ID


def test_metadata_request(api):
    video = resolve_video(LINK + "?si=sample")
    assert video.video_id == VIDEO_ID
    assert video.title == "Próba"
    assert video.playback_url is None
    api.assert_called_once_with(
        API_URL,
        params={"id": VIDEO_ID, "part": "snippet,contentDetails,status"},
        headers={"X-Goog-Api-Key": "test-key"},
        timeout=15,
        allow_redirects=False,
    )


def test_diagnostics_use_the_same_data(api):
    metadata = fetch_youtube_metadata(VIDEO_ID)
    assert metadata["duration_iso8601"] == "PT1M"
    assert metadata["embeddable"] is True


def test_watch_with_list_selects_only_one_video(api):
    assert (
        resolve_video(f"youtube.com/watch?v={VIDEO_ID}&list=PLabc").video_id == VIDEO_ID
    )
    api.assert_called_once()


@pytest.mark.parametrize("kind", ["live", "upcoming"])
def test_live_and_scheduled_videos(api, kind):
    api.return_value.json.return_value["items"][0]["snippet"][
        "liveBroadcastContent"
    ] = kind
    with pytest.raises(ValueError, match="Transmisje"):
        resolve_video(LINK)


def test_embedding_disabled(api):
    api.return_value.json.return_value["items"][0]["status"]["embeddable"] = False
    with pytest.raises(ValueError, match="osadzanie"):
        resolve_video(LINK)


def test_no_key(monkeypatch, api):
    monkeypatch.delenv("YOUTUBE_API_KEY")
    with pytest.raises(ValueError, match="YOUTUBE_API_KEY"):
        resolve_video(LINK)
    api.assert_not_called()


@pytest.mark.parametrize("status", [302, 400, 403, 429, 500])
def test_failure_never_includes_response_body(api, status):
    api.return_value.status_code = status
    api.return_value.json.return_value = {"error": {"message": "test-key"}}
    with pytest.raises(ValueError, match=str(status)) as exc:
        resolve_video(LINK)
    assert "test-key" not in str(exc.value)


@pytest.mark.parametrize(
    "result",
    [
        {"items": []},
        {},
        {"items": None},
        {"items": [{}]},
        {"items": [{"id": VIDEO_ID, "snippet": {"title": ""}}]},
    ],
)
def test_unavailable_or_malformed_result(api, result):
    api.return_value.json.return_value = result
    with pytest.raises(ValueError):
        resolve_video(LINK)


def test_not_json(api):
    api.return_value.json.side_effect = requests.exceptions.JSONDecodeError(
        "error", "", 0
    )
    with pytest.raises(ValueError, match="odpowiedź"):
        resolve_video(LINK)


def test_timeout_does_not_expose_secrets(api):
    api.side_effect = requests.Timeout("test-key")
    with pytest.raises(ValueError, match="połączyć") as exc:
        resolve_video(LINK)
    assert "test-key" not in str(exc.value)
