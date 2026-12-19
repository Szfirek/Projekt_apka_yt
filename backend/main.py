"""Zamień jeden lub kilka linków w katalog odtwarzacza Kadr."""

import argparse
import json
import sys
from pathlib import Path
from tempfile import TemporaryDirectory

from models import Video
from video_source import resolve_video

ANDROID_CATALOG = (
    Path(__file__).resolve().parents[1] / "android/app/src/debug/assets/videos.json"
)


def save_json(videos: list[Video], path: Path) -> str:
    if not videos:
        raise ValueError("Lista filmów jest pusta.")
    catalog = {"videos": [video.to_catalog_item() for video in videos]}
    result = json.dumps(catalog, ensure_ascii=False, indent=2)
    # Zamiana dopiero po zapisaniu całości chroni poprzedni katalog przed utratą.
    with TemporaryDirectory(dir=path.parent) as directory:
        temporary = Path(directory) / "videos.json"
        temporary.write_text(result + "\n", encoding="utf-8")
        temporary.replace(path)
    return result


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "urls", nargs="*", help="Adresy filmów w kolejności odtwarzania."
    )
    target = parser.add_mutually_exclusive_group()
    target.add_argument("-o", "--output", type=Path, default=Path("videos.json"))
    target.add_argument(
        "--android",
        action="store_true",
        help="Zapisz katalog dla wersji debug Androida.",
    )
    args = parser.parse_args(argv)
    path = ANDROID_CATALOG if args.android else args.output
    try:
        if not args.urls:
            print("Wklej link do filmu i naciśnij Enter:", file=sys.stderr)
            args.urls = [input()]
        videos = []
        for index, url in enumerate(args.urls, start=1):
            try:
                videos.append(resolve_video(url))
            except ValueError as exc:
                raise ValueError(f"Film nr {index} — {exc}") from exc
        if args.android:
            path.parent.mkdir(parents=True, exist_ok=True)
        result = save_json(videos, path)
    except (EOFError, KeyboardInterrupt):
        print("Anulowano.", file=sys.stderr)
        return 1
    except (ValueError, OSError) as exc:
        print(f"Błąd: {exc}", file=sys.stderr)
        return 1
    print(result)
    print(f"Zapisano wynik w {path.resolve()}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
