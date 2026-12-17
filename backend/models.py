from dataclasses import dataclass, asdict
from typing import Optional, Any, Dict, Literal


@dataclass
class Video:

    original_url: str

    source_type: Literal[
        "direct_mp4",
        "youtube",
        "unsupported"
    ]

    video_id: Optional[str] = None

    title: Optional[str] = None

    playback_url: Optional[str] = None

    duration: Optional[int] = None

    thumbnail: Optional[str] = None

    content_type: Optional[str] = None

    size_bytes: Optional[int] = None


    def to_dict(self) -> Dict[str, Any]:
        return asdict(self)


    @classmethod
    def from_dict(cls, data: Dict[str, Any]) -> "Video":
        return cls(
            video_id=data.get("video_id"),
            title=data.get("title"),
            original_url=data["original_url"],
            source_type=data["source_type"],
            playback_url=data.get("playback_url"),
            duration=data.get("duration"),
            thumbnail=data.get("thumbnail"),
            content_type=data.get("content_type"),
            size_bytes=data.get("size_bytes"),
        )