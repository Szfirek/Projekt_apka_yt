from contextlib import asynccontextmanager

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse
from sqlalchemy.exc import SQLAlchemyError

from config import Settings
from history import HistoryStore
from routes import router


def create_app(settings: Settings | None = None) -> FastAPI:
    settings = settings or Settings.load()
    store = HistoryStore(settings.database) if settings.token else None

    @asynccontextmanager
    async def lifespan(app: FastAPI):
        try:
            if store:
                store.start()
            yield
        finally:
            if store:
                store.close()

    app = FastAPI(title="Kadr API", version="0.2.0", lifespan=lifespan)
    app.state.settings = settings
    app.state.history = store
    app.include_router(router)

    @app.exception_handler(SQLAlchemyError)
    async def database_unavailable(request: Request, exc: SQLAlchemyError):
        return JSONResponse(
            status_code=503, content={"detail": "Baza jest niedostępna."}
        )

    return app


app = create_app()
