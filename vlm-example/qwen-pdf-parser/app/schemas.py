from typing import Any, Literal

from pydantic import BaseModel

PageStatus = Literal["ok", "error"]


class PageResult(BaseModel):
    """VLM output for a single rendered page."""

    page_number: int  # 1-based
    status: PageStatus = "ok"
    # What the VLM classified this page as (statement type, footnotes, other...)
    page_type: str | None = None
    # Structured extraction (tables, line items). Shape is prompt-driven;
    # kept as loose dict on purpose while you experiment.
    data: dict[str, Any] | None = None
    # Raw model text — always kept so nothing is lost if JSON parsing fails.
    raw_text: str | None = None
    error: str | None = None


class ParseResponse(BaseModel):
    filename: str
    num_pages: int
    pages_parsed: int
    model: str
    results: list[PageResult]


class HealthResponse(BaseModel):
    status: str
    model: str
    vlm_base_url: str
