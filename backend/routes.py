from secrets import compare_digest
from typing import Annotated

from fastapi import APIRouter, Depends, HTTPException, Request
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer

from errors import BlockedMp4, ProviderError, UnsupportedVideo, VideoUnavailable
from history import HistoryStore
from schemas import HistoryResponse, HistoryUpdate, ResolveRequest, ResolveResponse
from video_source import resolve_video

router = APIRouter()
bearer = HTTPBearer(auto_error=False)


def authorize(
    request: Request,
    credentials: Annotated[HTTPAuthorizationCredentials | None, Depends(bearer)],
):
    token = request.app.state.settings.token
    if token and (
        not credentials
        or not compare_digest(credentials.credentials.encode(), token.encode())
    ):
        raise HTTPException(
            status_code=401,
            detail="Sprawdź token Kadr.",
            headers={"WWW-Authenticate": "Bearer"},
        )


def history_store(
    request: Request, _: Annotated[None, Depends(authorize)]
) -> HistoryStore:
    store = request.app.state.history
    if store is None:
        raise HTTPException(status_code=503, detail="Historia wymaga tokenu Kadr.")
    return store


@router.get("/health")
def health(request: Request):
    if request.app.state.history is not None:
        request.app.state.history.check()
    return {"status": "ok"}


@router.post(
    "/resolve",
    response_model=ResolveResponse,
    response_model_exclude_none=True,
    dependencies=[Depends(authorize)],
)
def resolve(data: ResolveRequest, request: Request):
    try:
        video = resolve_video(data.url, mp4_hosts=request.app.state.settings.mp4_hosts)
    except BlockedMp4 as exc:
        raise HTTPException(403, "Niedozwolone źródło MP4.") from exc
    except VideoUnavailable as exc:
        raise HTTPException(404, "Film niedostępny") from exc
    except UnsupportedVideo as exc:
        raise HTTPException(400, str(exc)) from exc
    except ProviderError as exc:
        raise HTTPException(502, "Błąd pobierania danych filmu.") from exc
    except ValueError as exc:
        raise HTTPException(
            400, "Niepoprawny link lub nieobsługiwany format filmu."
        ) from exc
    return {"videos": [video.to_catalog_item()]}


@router.get("/history", response_model=HistoryResponse)
def read_history(store: Annotated[HistoryStore, Depends(history_store)]):
    return {"items": store.recent()}


@router.post("/history", response_model=HistoryResponse)
def save_history(
    data: HistoryUpdate, store: Annotated[HistoryStore, Depends(history_store)]
):
    return {"items": store.recent(data.items)}


@router.delete("/history", response_model=HistoryResponse)
def clear_history(
    store: Annotated[HistoryStore, Depends(history_store)]
):
    store.clear()
    return {"items": []}