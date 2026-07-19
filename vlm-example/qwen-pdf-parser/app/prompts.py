"""Prompts sent to the VLM.

Keep these here (not buried in service code) — prompt iteration is where
you'll spend most of your experimentation time.
"""

SYSTEM_PROMPT = """\
You are a meticulous financial document parser. You receive one page of a
financial report (possibly scanned, possibly in Turkish or another language)
and extract its content faithfully. Never invent numbers. Preserve the
original language of labels; do not translate. Preserve numbers exactly as
printed, including thousand separators and parentheses/minus signs for
negatives."""

# Single-pass prompt: classify the page AND extract tables in one call.
# Asking for strict JSON keeps downstream parsing simple.
PAGE_EXTRACTION_PROMPT = """\
Analyze this page image and return ONLY a JSON object (no markdown fences,
no commentary) with this shape:

{
  "page_type": one of ["income_statement", "balance_sheet", "cash_flow",
               "equity_statement", "footnotes", "audit_report", "cover",
               "table_of_contents", "other"],
  "language": ISO 639-1 code of the dominant language,
  "title": the page/section heading if visible, else null,
  "tables": [
    {
      "title": table caption or nearest heading, else null,
      "columns": ["...", "..."],          // header cells, left to right
      "rows": [["...", "..."], ...]       // each row's cells as strings
    }
  ],
  "notes_text": for footnote/narrative pages, the full text in reading
                order as a single string; null for pure table pages
}

Rules:
- Copy numbers character-for-character (e.g. "1.093.762.488", "(3.226.857)").
- Keep row labels with their indentation meaning: prefix sub-items with "  ".
- If a table spans the whole page with no header, infer minimal column names
  like ["label", "31.12.2024", "31.12.2023"] from context.
- If the page has no tables, "tables" must be [].
"""
