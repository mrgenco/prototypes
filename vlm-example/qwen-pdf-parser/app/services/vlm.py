"""Qwen VLM client.

Talks to any OpenAI-compatible /chat/completions endpoint that supports
image inputs — DashScope (hosted Qwen), vLLM, LM Studio, Ollama. This means
you can develop against a small local Qwen2.5-VL-7B and switch to
qwen-vl-max in production by changing two env vars.
"""

import asyncio
import json
import logging
import re
from typing import Any

from openai import APIError, APITimeoutError, AsyncOpenAI
from tenacity import (
    retry,
    retry_if_exception_type,
    stop_after_attempt,
    wait_exponential,
)

from app.config import Settings
from app.prompts import PAGE_EXTRACTION_PROMPT, SYSTEM_PROMPT
from app.schemas import PageResult
from app.services.pdf_to_images import PageImage

logger = logging.getLogger(__name__)

_JSON_FENCE = re.compile(r"^```(?:json)?\s*|\s*```$", re.MULTILINE)


class VlmClient:
    def __init__(self, settings: Settings):
        self._settings = settings
        self._client = AsyncOpenAI(
            base_url=settings.vlm_base_url,
            api_key=settings.vlm_api_key,
            timeout=settings.vlm_timeout_seconds,
            max_retries=0,  # we handle retries ourselves via tenacity
        )
        self._semaphore = asyncio.Semaphore(settings.vlm_concurrency)

    async def close(self) -> None:
        await self._client.close()

    async def parse_pages(self, pages: list[PageImage]) -> list[PageResult]:
        """Parse pages concurrently (bounded by vlm_concurrency).

        One failing page never fails the batch — it comes back as
        status="error" so the caller/frontend can retry just that page.
        """
        tasks = [self._parse_page_safe(p) for p in pages]
        return list(await asyncio.gather(*tasks))

    async def _parse_page_safe(self, page: PageImage) -> PageResult:
        async with self._semaphore:
            try:
                return await self._parse_page(page)
            except Exception as exc:
                logger.exception("VLM failed on page %d", page.page_number)
                return PageResult(
                    page_number=page.page_number,
                    status="error",
                    error=f"{type(exc).__name__}: {exc}",
                )

    @retry(
        retry=retry_if_exception_type((APITimeoutError, APIError)),
        stop=stop_after_attempt(3),
        wait=wait_exponential(multiplier=1, min=1, max=15),
        reraise=True,
    )
    async def _parse_page(self, page: PageImage) -> PageResult:
        response = await self._client.chat.completions.create(
            model=self._settings.vlm_model,
            max_tokens=self._settings.vlm_max_output_tokens,
            temperature=0.0,  # deterministic-ish extraction
            messages=[
                {"role": "system", "content": SYSTEM_PROMPT},
                {
                    "role": "user",
                    "content": [
                        {
                            "type": "image_url",
                            "image_url": {"url": page.as_data_url()},
                        },
                        {"type": "text", "text": PAGE_EXTRACTION_PROMPT},
                    ],
                },
            ],
        )
        raw = (response.choices[0].message.content or "").strip()
        data = _try_parse_json(raw)
        return PageResult(
            page_number=page.page_number,
            status="ok",
            page_type=data.get("page_type") if data else None,
            data=data,
            raw_text=raw,
        )


def _try_parse_json(text: str) -> dict[str, Any] | None:
    """Models sometimes wrap JSON in ``` fences or add stray prose.
    Be forgiving; return None if it's truly not JSON (raw_text still has it).
    """
    candidate = _JSON_FENCE.sub("", text).strip()
    try:
        parsed = json.loads(candidate)
        return parsed if isinstance(parsed, dict) else None
    except json.JSONDecodeError:
        pass
    # Last resort: grab the outermost {...} block
    start, end = candidate.find("{"), candidate.rfind("}")
    if start != -1 and end > start:
        try:
            parsed = json.loads(candidate[start : end + 1])
            return parsed if isinstance(parsed, dict) else None
        except json.JSONDecodeError:
            return None
    return None
