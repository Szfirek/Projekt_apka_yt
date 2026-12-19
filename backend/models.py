from dataclasses import dataclass
from typing import Literal


@dataclass(frozen=True)
class Video:
    original_url: str
    source_type: Literal["direct_mp4", "youtube"]
    video_id: str
    title: str
    playback_url: str | None = None
    content_type: str | None = None
    size_bytes: int | None = None
    author: str | None = None
    duration_seconds: int | None = None
    thumbnail_url: str | None = None

    def to_catalog_item(self) -> dict[str, str | int]:
        if self.source_type == "youtube":
            item = {"type": "youtube", "title": self.title, "videoId": self.video_id}
            if self.author:
                item["author"] = self.author
            if self.duration_seconds:
                item["durationSeconds"] = self.duration_seconds
            if self.thumbnail_url:
                item["thumbnailUrl"] = self.thumbnail_url
            return item
        if not self.playback_url:
            raise ValueError("Brak adresu pliku MP4.")
        return {
            "type": "mp4",
            "title": self.title,
            "videoId": self.video_id,
            "url": self.playback_url,
        }
