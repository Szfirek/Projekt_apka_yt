from fastapi import FastAPI
from typing import Literal

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

from video_source import resolve_video



app = FastAPI(
    title="Kadr API",
    description="API do rozpoznawania źródeł i pobierania danych filmów.",
    version="0.1.0"
)

class ResolveRequest(BaseModel):
    url: str = Field(min_length=1)

class YouTubeVideo(BaseModel):
    type: Literal["youtube"]
    title: str
    videoId: str

    
class Mp4Video(BaseModel):
    type: Literal["mp4"]
    title: str
    videoId: str
    url: str

class ResolveResponse(BaseModel):
    videos: list[YouTubeVideo | Mp4Video]

@app.post("/resolve", response_model=ResolveResponse)
def resolve(data: ResolveRequest):
    try:
        video = resolve_video(data.url)
        item = video.to_catalog_item()

    except ValueError as exc:
        raise HTTPException(
            status_code=400,
            detail=str(exc)
        ) from exc

    return {"videos": [item]}
