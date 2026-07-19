"""Render PDF pages to images with PyMuPDF.

PyMuPDF is chosen over pdf2image because it needs no system-level poppler
install — one less thing to break in Docker/CI. It handles both text-based
and scanned PDFs identically (we always rasterize).
"""

import base64
from dataclasses import dataclass

import fitz  # PyMuPDF


class PdfError(ValueError):
    """Raised for invalid/corrupt/oversized PDFs (maps to HTTP 4xx)."""


@dataclass(frozen=True)
class PageImage:
    page_number: int  # 1-based
    image_bytes: bytes
    mime_type: str
    width: int
    height: int

    def as_data_url(self) -> str:
        b64 = base64.b64encode(self.image_bytes).decode("ascii")
        return f"data:{self.mime_type};base64,{b64}"


def pdf_page_count(pdf_bytes: bytes) -> int:
    with _open(pdf_bytes) as doc:
        return doc.page_count


def render_pdf_to_images(
    pdf_bytes: bytes,
    *,
    dpi: int = 200,
    image_format: str = "png",
    max_pages: int | None = None,
    page_numbers: list[int] | None = None,
) -> list[PageImage]:
    """Rasterize pages of a PDF.

    Args:
        pdf_bytes: raw PDF file content.
        dpi: render resolution. 200 works well for financial tables.
        image_format: "png" (lossless — best for text/tables) or "jpeg".
        max_pages: hard cap; raises PdfError if the doc exceeds it.
        page_numbers: optional explicit 1-based page selection.
    """
    fmt = image_format.lower()
    if fmt not in {"png", "jpeg", "jpg"}:
        raise PdfError(f"Unsupported image format: {image_format}")
    if fmt == "jpg":
        fmt = "jpeg"
    mime = f"image/{fmt}"

    with _open(pdf_bytes) as doc:
        if max_pages is not None and doc.page_count > max_pages:
            raise PdfError(
                f"PDF has {doc.page_count} pages; limit is {max_pages}. "
                "Pass explicit page_numbers or raise max_pages."
            )

        if page_numbers:
            bad = [p for p in page_numbers if p < 1 or p > doc.page_count]
            if bad:
                raise PdfError(f"Page(s) out of range: {bad} (document has {doc.page_count})")
            indices = [p - 1 for p in page_numbers]
        else:
            indices = range(doc.page_count)

        zoom = dpi / 72  # PDF native resolution is 72 DPI
        matrix = fitz.Matrix(zoom, zoom)

        images: list[PageImage] = []
        for i in indices:
            page = doc.load_page(i)
            pix = page.get_pixmap(matrix=matrix, alpha=False)
            images.append(
                PageImage(
                    page_number=i + 1,
                    image_bytes=pix.tobytes(fmt),
                    mime_type=mime,
                    width=pix.width,
                    height=pix.height,
                )
            )
        return images


def _open(pdf_bytes: bytes) -> fitz.Document:
    if not pdf_bytes:
        raise PdfError("Empty file.")
    try:
        doc = fitz.open(stream=pdf_bytes, filetype="pdf")
    except Exception as exc:  # PyMuPDF raises generic RuntimeError/ValueError
        raise PdfError(f"Could not open PDF: {exc}") from exc
    if doc.is_encrypted and not doc.authenticate(""):
        doc.close()
        raise PdfError("PDF is password-protected.")
    if doc.page_count == 0:
        doc.close()
        raise PdfError("PDF has no pages.")
    return doc
