"""Opcjonalna diagnostyka metadanych po ID, bez zapisywania katalogu."""

import json

from youtube import fetch_youtube_metadata


def main() -> None:
    try:
        result = fetch_youtube_metadata(input("Podaj ID filmu: ").strip())
    except ValueError as exc:
        raise SystemExit(str(exc)) from None
    print(json.dumps(result, indent=2, ensure_ascii=False))


if __name__ == "__main__":
    main()
