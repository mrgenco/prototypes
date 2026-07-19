from functools import lru_cache

from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """All knobs live here. Override via environment variables or a .env file."""

    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8")

    # --- VLM backend (OpenAI-compatible) ---------------------------------
    # DashScope (Alibaba Cloud, hosts official Qwen VLMs):
    #   base_url = https://dashscope-intl.aliyuncs.com/compatible-mode/v1
    #   model    = qwen-vl-max  (or qwen2.5-vl-72b-instruct, qwen2.5-vl-7b-instruct)
    # Local vLLM:
    #   base_url = http://localhost:8000/v1
    #   model    = Qwen/Qwen2.5-VL-7B-Instruct
    # Ollama:
    #   base_url = http://localhost:11434/v1
    #   model    = qwen2.5vl
    vlm_base_url: str = "http://localhost:8000/v1"
    vlm_api_key: str = "not-needed-for-local"
    vlm_model: str = "Qwen/Qwen2.5-VL-7B-Instruct"
    vlm_timeout_seconds: float = 120.0
    vlm_max_retries: int = 2
    vlm_max_output_tokens: int = 4096
    # How many pages to send to the VLM concurrently.
    # Keep low for local GPUs; hosted APIs tolerate more.
    vlm_concurrency: int = 2

    # --- PDF rendering ---------------------------------------------------
    # 200 DPI is a good default for dense financial tables.
    # 150 is cheaper; 300 for tiny scanned print.
    render_dpi: int = 200
    image_format: str = "png"  # png (lossless, best for text) or jpeg

    # --- Upload guardrails -----------------------------------------------
    max_upload_mb: int = 50
    max_pages: int = 100


@lru_cache
def get_settings() -> Settings:
    return Settings()
