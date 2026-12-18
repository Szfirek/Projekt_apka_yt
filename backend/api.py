from typing import Literal

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

from video_source import resolve_video
from errors import (BlockedMp4,MissingApiKey,ProviderError,VideoUnavailable,)


app = FastAPI(
    title="Kadr API",
    description="API do rozpoznawania źródeł i pobierania danych filmów.",
    version="0.1.0"
)

MP4_HOSTS: frozenset[str] = frozenset()

"""=======================================
   =======================================
MP4_HOSTS = frozenset({
    "cdn.twojadomena.pl",
    "filmy.twojadomena.pl",      w taki sposob mozna dodac swoj zaufany serwer              
})

   =======================================
   ======================================="""





class ResolveRequest(BaseModel):
    url: str = Field(min_length=1, max_length=2048)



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
        video = resolve_video(
            data.url,
            mp4_hosts=MP4_HOSTS
        )

    except BlockedMp4 as exc:
        raise HTTPException(
            status_code=403,
            detail=str(exc)
        ) from exc

    except VideoUnavailable as exc:
        raise HTTPException(
            status_code=404,
            detail=str(exc)
        ) from exc

    except MissingApiKey:
        raise HTTPException(
            status_code=503,
            detail="Obsługa YouTube nie jest skonfigurowana."
        ) from None

    except ProviderError:
        raise HTTPException(
            status_code=502,
            detail="Nie udało się pobrać danych z serwera filmu."
        ) from None

    except ValueError:
        raise HTTPException(
            status_code=400,
            detail="Niepoprawny link lub nieobsługiwany format filmu."
        ) from None

    return {
        "videos": [video.to_catalog_item()]
    }