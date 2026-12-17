import argparse
import json
import sys
from dataclasses import asdict
from pathlib import Path

from models import Video
from video_source import resolve_video, validate_url


def read_url() -> str:
    print("Wklej link do filmu i naciśnij Enter:", file=sys.stderr)
    return validate_url(input())


def save_json(video: Video, path: Path) -> str:
    result = json.dumps(
        asdict(video),
        ensure_ascii=False,
        indent=2
    )

    path.write_text(result + "\n", encoding="utf-8")

    return result


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Sprawdź źródło filmu i zapisz wynik JSON."
    )

    parser.add_argument(
        "url",
        nargs="?",
        help="Adres filmu. Bez argumentu program zapyta o link."
    )

    parser.add_argument(
        "-o",
        "--output",
        type=Path,
        default=Path("video.json"),
        help="Ścieżka wyniku (domyślnie video.json)."
    )

    args = parser.parse_args()

    try:
        url = args.url if args.url is not None else read_url()

        video = resolve_video(url)

        result = save_json(video, args.output)

    except (EOFError, KeyboardInterrupt):
        print(
            "\nAnulowano wprowadzanie linku.",
            file=sys.stderr
        )
        return 1

    except (ValueError, OSError) as exc:
        print(f"Błąd: {exc}", file=sys.stderr)
        return 1

    print(result)

    if video.source_type == "youtube":
        print(
            "Rozpoznano YouTube. Ten etap nie pobiera strumienia YouTube.",
            file=sys.stderr
        )

    elif video.source_type == "unsupported":
        print(
            "Nieobsługiwane źródło. Użyj bezpośredniego adresu .mp4.",
            file=sys.stderr
        )

    print(
        f"Zapisano wynik w {args.output.resolve()}",
        file=sys.stderr
    )

    return 0


if __name__ == "__main__":
    sys.exit(main())