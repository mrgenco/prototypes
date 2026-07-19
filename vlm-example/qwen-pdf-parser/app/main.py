import logging
from contextlib import asynccontextmanager

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from app.config import get_settings
from app.routers import parse
from app.schemas import HealthResponse
from app.services.vlm import VlmClient

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s: %(message)s")


@asynccontextmanager
async def lifespan(app: FastAPI):
    settings = get_settings()
    app.state.vlm = VlmClient(settings)  # one shared client, reused across requests
    yield
    await app.state.vlm.close()


app = FastAPI(
    title="Qwen PDF Parser",
    description="Parse financial PDFs (statements + footnotes) page-by-page with a Qwen VLM.",
    version="0.1.0",
    lifespan=lifespan,
)

# Lock allow_origins down to your frontend's origin before deploying.
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)

app.include_router(parse.router)


@app.get("/health", response_model=HealthResponse)
async def health() -> HealthResponse:
    s = get_settings()
    return HealthResponse(status="ok", model=s.vlm_model, vlm_base_url=s.vlm_base_url)
