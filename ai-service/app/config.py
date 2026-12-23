from pathlib import Path

from pydantic_settings import BaseSettings, SettingsConfigDict

_DEFAULT_CORPUS_DIR = str(Path(__file__).resolve().parents[2] / "corpus")


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    app_env: str = "local"
    log_level: str = "INFO"
    ai_provider_mode: str = "mock"  # mock | live

    anthropic_api_key: str = ""
    llm_extraction_model: str = "TODO-VERIFY-PIN-MODEL-ID"
    llm_explanation_model: str = "TODO-VERIFY-PIN-MODEL-ID"
    llm_guard_model: str = "TODO-VERIFY-PIN-MODEL-ID"

    embedding_provider: str = "mock"  # mock | live (pin EMBEDDING_MODEL & EMBEDDING_API_KEY)
    embedding_model: str = "TODO-VERIFY-PIN-MODEL-ID"
    embedding_api_key: str = ""
    embedding_dimension: int = 1024

    asr_provider: str = "mock"  # mock | bhashini | ai4bharat | whisper
    tts_provider: str = "mock"  # mock | browser | bhashini

    pg_dsn: str = ""
    corpus_dir: str = _DEFAULT_CORPUS_DIR
    retrieval_min_score: float = 0.25


settings = Settings()
