import re
import secrets
from pathlib import Path


def configure(path: Path) -> None:
    path.touch(mode=0o600, exist_ok=True)
    lines = path.read_text(encoding="utf-8").splitlines()
    changed = False
    for key in ("KADR_API_TOKEN", "POSTGRES_PASSWORD"):
        positions = [
            i
            for i, line in enumerate(lines)
            if re.match(rf"^\s*(?:export\s+)?{key}\s*=", line)
        ]
        if positions:
            index = positions[-1]
            if lines[index].partition("=")[2].strip() not in ("", "''", '""'):
                continue
            lines[index] = f"{key}={secrets.token_urlsafe(32)}"
        else:
            lines.append(f"{key}={secrets.token_urlsafe(32)}")
        changed = True
    if changed:
        path.write_text("\n".join(lines) + "\n", encoding="utf-8")


if __name__ == "__main__":
    configure(Path(__file__).with_name(".env"))
    print(
        "Konfiguracja gotowa. Skopiuj KADR_API_TOKEN z backend/.env do ustawień Kadr."
    )
