"""Experiment loop without the HTTP layer.

Usage:
    python scripts/run_local.py samples/altinkilic.pdf --pages 7 8 9 -o out.json
    python scripts/run_local.py samples/altinkilic.pdf --dump-images out_images/

--dump-images is handy on its own: eyeball the rendered pages to pick a DPI
before spending tokens on the VLM.
"""

import argparse
import asyncio
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from app.config import get_settings  # noqa: E402
from app.services.pdf_to_images import render_pdf_to_images  # noqa: E402
from app.services.vlm import VlmClient  # noqa: E402


async def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("pdf", type=Path)
    ap.add_argument("--pages", type=int, nargs="*", help="1-based page numbers (default: all)")
    ap.add_argument("--dpi", type=int, default=None)
    ap.add_argument("-o", "--output", type=Path, default=Path("out.json"))
    ap.add_argument("--dump-images", type=Path, help="Write rendered pages here and exit (no VLM call)")
    args = ap.parse_args()

    settings = get_settings()
    images = render_pdf_to_images(
        args.pdf.read_bytes(),
        dpi=args.dpi or settings.render_dpi,
        image_format=settings.image_format,
        max_pages=settings.max_pages,
        page_numbers=args.pages or None,
    )
    print(f"Rendered {len(images)} page(s) at {args.dpi or settings.render_dpi} DPI")

    if args.dump_images:
        args.dump_images.mkdir(parents=True, exist_ok=True)
        for img in images:
            path = args.dump_images / f"page_{img.page_number:03d}.{settings.image_format}"
            path.write_bytes(img.image_bytes)
            print(f"  wrote {path} ({img.width}x{img.height})")
        return

    vlm = VlmClient(settings)
    try:
        results = await vlm.parse_pages(images)
    finally:
        await vlm.close()

    payload = [r.model_dump() for r in sorted(results, key=lambda r: r.page_number)]
    args.output.write_text(json.dumps(payload, ensure_ascii=False, indent=2), encoding="utf-8")

    ok = sum(1 for r in results if r.status == "ok")
    print(f"Parsed {ok}/{len(results)} pages OK -> {args.output}")
    for r in results:
        if r.status == "error":
            print(f"  page {r.page_number} FAILED: {r.error}")


if __name__ == "__main__":
    asyncio.run(main())
