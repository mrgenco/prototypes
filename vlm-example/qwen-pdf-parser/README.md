# Qwen PDF Parser

Parse financial PDFs (income statement, balance sheet, cash flow, footnotes) with a Qwen vision-language model. Works for both text-based and scanned PDFs because every page is rasterized to an image before being sent to the VLM — the pipeline doesn't care whether a text layer exists.

## Pipeline

```
PDF upload ──► PyMuPDF renders each page to PNG (200 DPI)
           ──► each page image + extraction prompt ──► Qwen VLM (OpenAI-compatible API)
           ──► JSON per page: page_type, tables (columns/rows), notes_text
           ──► ParseResponse (per-page results, errors isolated per page)
```

Design choices worth knowing:

- **PyMuPDF over pdf2image**: no system poppler dependency, easy Docker builds, and it rasterizes text-based and scanned PDFs identically.
- **OpenAI-compatible client**: the same code talks to DashScope (hosted Qwen), local vLLM, LM Studio, or Ollama. Switch backends with two env vars.
- **Per-page isolation**: one bad page returns `status: "error"` for that page only; the rest of the document still parses. `raw_text` is always kept, so even if the model returns malformed JSON you never lose the output.
- **Bounded concurrency**: pages are parsed in parallel behind a semaphore (`VLM_CONCURRENCY`), which keeps a local GPU from being flooded.

## Setup

Python 3.11+ (3.12 recommended — Python has no official LTS; 3.12 is the current widely-supported stable line).

```bash
python -m venv .venv && source .venv/bin/activate
pip install -e ".[dev]"
cp .env.example .env   # then pick a backend and fill it in
```

### Backend options

| Backend | VLM_BASE_URL | VLM_MODEL |
|---|---|---|
| DashScope (hosted) | `https://dashscope-intl.aliyuncs.com/compatible-mode/v1` | `qwen-vl-max` |
| vLLM (local GPU) | `http://localhost:8000/v1` | `Qwen/Qwen2.5-VL-7B-Instruct` |
| Ollama | `http://localhost:11434/v1` | `qwen2.5vl` |

To serve locally with vLLM:

```bash
vllm serve Qwen/Qwen2.5-VL-7B-Instruct --max-model-len 16384
```

## Experiment loop (no server needed)

```bash
# 1) First, just look at the rendered pages — pick a DPI that keeps small
#    table digits legible before spending any tokens:
python scripts/run_local.py samples/altinkilic.pdf --dump-images out_images/

# 2) Parse a few specific pages (1-based):
python scripts/run_local.py samples/altinkilic.pdf --pages 7 8 9 -o out.json

# 3) Whole document:
python scripts/run_local.py samples/altinkilic.pdf
```

Iterate on `app/prompts.py` — that's where extraction quality lives.

## Run the API

```bash
fastapi dev app/main.py        # dev, auto-reload
fastapi run app/main.py        # prod-ish
```

Interactive docs at http://localhost:8000/docs

```bash
curl -F "file=@samples/altinkilic.pdf" "http://localhost:8000/v1/parse?pages=7-9" | jq
```

Response shape:

```json
{
  "filename": "altinkilic.pdf",
  "num_pages": 3,
  "pages_parsed": 3,
  "model": "qwen-vl-max",
  "results": [
    {
      "page_number": 7,
      "status": "ok",
      "page_type": "balance_sheet",
      "data": {
        "page_type": "balance_sheet",
        "language": "tr",
        "tables": [{ "columns": ["...", "31.12.2024", "31.12.2023"], "rows": [["Stoklar", "1.093.762.488", "832.147.541"]] }]
      },
      "raw_text": "..."
    }
  ]
}
```

## Tests

```bash
pytest
```

## Tuning cheat sheet

| Symptom | Knob |
|---|---|
| Small digits misread in dense tables | `RENDER_DPI=300` |
| Slow / GPU OOM locally | `VLM_CONCURRENCY=1`, smaller model |
| Truncated output on footnote-heavy pages | `VLM_MAX_OUTPUT_TOKENS` up, or split extraction into two prompts (tables vs. notes) |
| Numbers hallucinated | Lower DPI is usually the culprit; also try `qwen2.5-vl-72b` / `qwen-vl-max` |

## Where to take it next (deliberately not included yet)

- **Async jobs**: for 50+ page documents, `/v1/parse` will hold the HTTP connection for minutes. Add a `POST /v1/jobs` + `GET /v1/jobs/{id}` pattern (in-memory dict first, then Redis/DB).
- **Strict schemas per statement type**: once prompts stabilize, replace the loose `data: dict` with typed models (`IncomeStatement`, `BalanceSheet`, ...) and validate.
- **Cross-page stitching**: financial tables that continue across pages need a post-processing merge step.
- **Auth + rate limiting** before exposing to a real frontend.
