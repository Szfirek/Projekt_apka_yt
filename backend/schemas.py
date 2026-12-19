from time import time
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator


class ResolveRequest(BaseModel):
    url: str = Field(min_length=1, max_length=2048)


class YouTubeVideo(BaseModel):
    type: Literal["youtube"]
    title: str
    videoId: str
    author: str | None = None
    durationSeconds: int | None = None
    thumbnailUrl: str | None = None


class Mp4Video(BaseModel):
    type: Literal["mp4"]
    title: str
    videoId: str
    url: str


class ResolveResponse(BaseModel):
    videos: list[YouTubeVideo | Mp4Video]


class HistoryItem(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True, strict=True)

    videoId: str = Field(pattern=r"^[a-zA-Z0-9_-]{11}$")
    title: str = Field(min_length=1, max_length=500, pattern=r"^[^\x00]+$")
    positionMs: int = Field(ge=0, le=604800000)
    watchedAtMs: int = Field(gt=0)


class HistoryResponse(BaseModel):
    items: list[HistoryItem]


class HistoryUpdate(BaseModel):
    model_config = ConfigDict(extra="forbid")
    items: list[HistoryItem] = Field(min_length=1, max_length=50)

    @field_validator("items")
    @classmethod
    def validate_updates(cls, items):
        if len({item.videoId for item in items}) != len(items):
            raise ValueError("Powtórzony film.")
        if any(item.watchedAtMs > int(time() * 1000) + 600000 for item in items):
            raise ValueError("Sprawdź zegar urządzenia.")
        return items
