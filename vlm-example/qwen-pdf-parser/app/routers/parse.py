import logging

from fastapi import APIRouter, File, HTTPException, Query, Request, UploadFile

from app.config import get_settings
from app.schemas import ParseResponse
from app.services.pdf_to_images import PdfError, render_pdf_to_images
from app.services.vlm import VlmClient

logger = logging.getLogger(__name__)
router = APIRouter(prefix="/v1", tags=["parse"])


@router.post("/parse", response_model=ParseResponse)
async def parse_pdf(
    request: Request,
    file: UploadFile = File(..., description="A PDF (text-based or scanned)"),
    pages: str | None = Query(
        default=None,
        description="Optional 1-based page selection, e.g. '1,3,5' or '2-6'. "
        "Omit to parse the whole document.",
    ),
    dpi: int | None = Query(default=None, ge=72, le=400),
) -> ParseResponse:
    settings = get_settings()

    if file.content_type not in ("application/pdf", "application/octet-stream", None):
        raise HTTPException(415, f"Expected a PDF, got content-type {file.content_type!r}")

    pdf_bytes = await file.read()
    max_bytes = settings.max_upload_mb * 1024 * 1024
    if len(pdf_bytes) > max_bytes:
        raise HTTPException(413, f"File exceeds {settings.max_upload_mb} MB limit")

    try:
        page_numbers = _parse_page_selection(pages)
        images = render_pdf_to_images(
            pdf_bytes,
            dpi=dpi or settings.render_dpi,
            image_format=settings.image_format,
            max_pages=settings.max_pages,
            page_numbers=page_numbers,
        )
    except PdfError as exc:
        raise HTTPException(400, str(exc)) from exc

    vlm: VlmClient = request.app.state.vlm
    results = await vlm.parse_pages(images)

    return ParseResponse(
        filename=file.filename or "upload.pdf",
        num_pages=len(images),
        pages_parsed=sum(1 for r in results if r.status == "ok"),
        model=settings.vlm_model,
        results=sorted(results, key=lambda r: r.page_number),
    )


def _parse_page_selection(spec: str | None) -> list[int] | None:
    """'1,3,5-7' -> [1, 3, 5, 6, 7]. None -> None (all pages)."""
    if not spec:
        return None
    pages: set[int] = set()
    try:
        for chunk in spec.split(","):
            chunk = chunk.strip()
            if "-" in chunk:
                lo, hi = (int(x) for x in chunk.split("-", 1))
                if lo > hi:
                    raise ValueError
                pages.update(range(lo, hi + 1))
            else:
                pages.add(int(chunk))
    except ValueError:
        raise PdfError(f"Invalid page selection: {spec!r} (use e.g. '1,3,5-7')")
    return sorted(pages)
