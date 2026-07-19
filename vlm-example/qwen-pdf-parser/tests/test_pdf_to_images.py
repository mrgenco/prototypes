import fitz
import pytest

from app.services.pdf_to_images import PdfError, pdf_page_count, render_pdf_to_images


def make_pdf(num_pages: int = 3) -> bytes:
    doc = fitz.open()
    for i in range(num_pages):
        page = doc.new_page()
        page.insert_text((72, 72), f"Page {i + 1}")
    return doc.tobytes()


def test_renders_all_pages():
    images = render_pdf_to_images(make_pdf(3), dpi=100)
    assert [img.page_number for img in images] == [1, 2, 3]
    assert all(img.mime_type == "image/png" for img in images)
    assert all(len(img.image_bytes) > 0 for img in images)


def test_page_selection():
    images = render_pdf_to_images(make_pdf(5), dpi=100, page_numbers=[2, 4])
    assert [img.page_number for img in images] == [2, 4]


def test_page_out_of_range():
    with pytest.raises(PdfError, match="out of range"):
        render_pdf_to_images(make_pdf(2), page_numbers=[3])


def test_max_pages_enforced():
    with pytest.raises(PdfError, match="limit"):
        render_pdf_to_images(make_pdf(5), max_pages=2)


def test_invalid_pdf():
    with pytest.raises(PdfError):
        render_pdf_to_images(b"definitely not a pdf")


def test_empty_bytes():
    with pytest.raises(PdfError, match="Empty"):
        render_pdf_to_images(b"")


def test_data_url_prefix():
    (img,) = render_pdf_to_images(make_pdf(1), dpi=100)
    assert img.as_data_url().startswith("data:image/png;base64,")


def test_page_count():
    assert pdf_page_count(make_pdf(4)) == 4
