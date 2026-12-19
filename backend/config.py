import os
import re
from dataclasses import dataclass, field
from pathlib import Path

from dotenv import dotenv_values
from sqlalchemy import URL

ROOT = Path(__file__).resolve().parent


@dataclass(frozen=True)
class Settings:
    token: str = field(default="", repr=False)
    mp4_hosts: frozenset[str] = frozenset()
    database: str | URL = field(
        default_factory=lambda: URL.create(
            "sqlite", database=str(ROOT / "kadr.sqlite3")
        ),
        repr=False,
    )

    @classmethod
    def load(cls):
        env = {**dotenv_values(ROOT / ".env"), **os.environ}
        token = (env.get("KADR_API_TOKEN") or "").strip()
        if token and not re.fullmatch(r"[a-zA-Z0-9_-]{32,128}", token):
            raise ValueError(
                "KADR_API_TOKEN wymaga 32–128 znaków A-Z, a-z, 0-9, _ lub -."
            )
        hosts = frozenset(
            name.strip().lower()
            for name in (env.get("KADR_MP4_HOSTS") or "").split(",")
            if name.strip()
        )
        if env.get("POSTGRES_HOST"):
            database = URL.create(
                "postgresql+psycopg",
                username=env.get("POSTGRES_USER", "kadr"),
                password=env.get("POSTGRES_PASSWORD"),
                host=env["POSTGRES_HOST"],
                port=int(env.get("POSTGRES_PORT", "5432")),
                database=env.get("POSTGRES_DB", "kadr"),
            )
            return cls(token, hosts, database)
        return cls(token, hosts)
