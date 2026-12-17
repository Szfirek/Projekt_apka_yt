import json
from pathlib import Path

import main
import pytest

LINK = "https://www.youtube.com/watch?v=t-ttQuXhhZU"
MP4 = "https://example.org/M%C3%B3j%20film.mp4"
ROOT = Path(__file__).resolve().parents[2]


def test_catalog_matches_kotlin_fixture(tmp_path, api, mp4, capsys):
    path = tmp_path / "videos.json"
    assert main.main([LINK, MP4, "-o", str(path)]) == 0
    expected = ROOT / "android/app/src/test/resources/videos.json"
    data = path.read_text(encoding="utf-8")
    assert json.loads(data) == json.loads(expected.read_text(encoding="utf-8"))
    output = capsys.readouterr()
    assert output.out == data
    assert "test-key" not in data + output.err


def test_android_output_uses_debug_overlay(tmp_path, monkeypatch, mp4):
    assert main.ANDROID_CATALOG == ROOT / "android/app/src/debug/assets/videos.json"
    target = tmp_path / "debug/assets/videos.json"
    monkeypatch.setattr(main, "ANDROID_CATALOG", target)
    monkeypatch.delenv("YOUTUBE_API_KEY")
    assert main.main(["--android", MP4]) == 0
    assert json.loads(target.read_text(encoding="utf-8"))["videos"][0]["url"] == MP4


def test_interactive_default(tmp_path, monkeypatch, api):
    monkeypatch.chdir(tmp_path)
    monkeypatch.setattr("builtins.input", lambda: LINK)
    assert main.main([]) == 0
    item = json.loads(Path("videos.json").read_text(encoding="utf-8"))["videos"][0]
    assert item == {"type": "youtube", "title": "Próba", "videoId": "t-ttQuXhhZU"}


def test_failure_preserves_catalog(tmp_path, api, capsys):
    target = tmp_path / "videos.json"
    target.write_text("poprzedni", encoding="utf-8")
    assert (
        main.main([LINK, "https://youtube.com/playlist?list=PL123", "-o", str(target)])
        == 1
    )
    assert target.read_text(encoding="utf-8") == "poprzedni"
    assert "Film nr 2" in capsys.readouterr().err


def test_failed_write_cleans_temporary_file(tmp_path, api):
    assert main.main([LINK, "-o", str(tmp_path)]) == 1
    assert list(tmp_path.iterdir()) == []


def test_empty_catalog(tmp_path):
    with pytest.raises(ValueError):
        main.save_json([], tmp_path / "videos.json")
