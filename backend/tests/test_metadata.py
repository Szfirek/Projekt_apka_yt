from unittest.mock import patch

import pytest
from yt_dlp.utils import DownloadError, ExtractorError

from errors import ProviderError, UnsupportedVideo, VideoUnavailable
from video_source import resolve_video
from youtube import fetch_youtube_metadata

VIDEO_ID = "t-ttQuXhhZU"
LINK = "https://youtu.be/" + VIDEO_ID


def test_metadata_request(api):
    video = resolve_video(LINK + "?si=sample")
    assert video.video_id == VIDEO_ID
    assert video.title == "Próba"
    assert video.playback_url is None
    api.assert_called_once_with(
        f"https://www.youtube.com/watch?v={VIDEO_ID}", download=False
    )


def test_diagnostics_use_the_same_data(api):
    api.return_value.update(
        duration=61.4,
        uploader="Kanał",
        thumbnail="https://i.ytimg.com/vi/abc/thumb.jpg",
    )
    metadata = fetch_youtube_metadata(VIDEO_ID)
    assert metadata["duration_seconds"] == 61
    assert metadata["channel"] == "Kanał"
    assert metadata["thumbnail"] == api.return_value["thumbnail"]


def test_watch_with_list_selects_only_one_video(api):
    assert (
        resolve_video(f"youtube.com/watch?v={VIDEO_ID}&list=PLabc").video_id == VIDEO_ID
    )
    api.assert_called_once_with(
        f"https://www.youtube.com/watch?v={VIDEO_ID}", download=False
    )


@pytest.mark.parametrize("kind", ["is_live", "is_upcoming", "post_live"])
def test_live_and_scheduled_videos(api, kind):
    api.return_value["live_status"] = kind
    with pytest.raises(UnsupportedVideo, match="Transmisje"):
        resolve_video(LINK)


@pytest.mark.parametrize(
    "access", ["private", "subscriber_only", "needs_auth", "premium_only"]
)
def test_restricted_video(api, access):
    api.return_value["availability"] = access
    with pytest.raises(VideoUnavailable):
        resolve_video(LINK)


def test_no_key_or_media_download(monkeypatch):
    monkeypatch.delenv("YOUTUBE_API_KEY", raising=False)
    with patch("metadata_provider.YoutubeDL") as client:
        extract = client.return_value.__enter__.return_value.extract_info
        extract.return_value = {
            "id": VIDEO_ID,
            "title": "Test",
            "url": "private",
            "duration": 120,
        }
        assert "private" not in str(resolve_video(LINK).to_catalog_item())
        options = client.call_args.args[0]
        assert options["skip_download"] and options["noplaylist"]
        assert extract.call_args.kwargs["download"] is False


@pytest.mark.parametrize(
    "result",
    [None, [], {}, {"id": "other", "title": "title"}, {"id": VIDEO_ID, "title": "  "}],
)
def test_unavailable_or_malformed_result(api, result):
    api.return_value = result
    with pytest.raises(ProviderError):
        resolve_video(LINK)


@pytest.mark.parametrize("failure", [OSError("test-key"), DownloadError("test-key")])
def test_failure_never_includes_response_body(api, failure):
    api.side_effect = failure
    with pytest.raises(ProviderError) as exc:
        resolve_video(LINK)
    assert "test-key" not in str(exc.value)


def test_extractor_unavailable(api):
    unavailable = ExtractorError("test-key", expected=True)
    api.side_effect = DownloadError(
        "failed", exc_info=(ExtractorError, unavailable, None)
    )
    with pytest.raises(VideoUnavailable):
        resolve_video(LINK)


def test_unsupported_thumbnail_is_ignored(api):
    api.return_value["thumbnail"] = "https://i.ytimg.com.example.org/test.jpg"
    assert resolve_video(LINK).thumbnail_url is None


def test_reject_invalid_id_before_network(api):
    with pytest.raises(ValueError):
        fetch_youtube_metadata("bad")
    api.assert_not_called()
