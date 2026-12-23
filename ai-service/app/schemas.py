from typing import Any, Literal

from pydantic import BaseModel, Field

LanguageCode = Literal["en", "hi", "te", "hi-en", "te-en"]


class FactValue(BaseModel):
    value: Any = None
    source: Literal["voice", "doc", "manual"] = "voice"
    confidence: float = Field(ge=0.0, le=1.0)
    confirmed: bool = False


class Citation(BaseModel):
    passage_id: str
    title: str
    url: str
    page: int | None = None


class Passage(BaseModel):
    id: str
    source_id: str | None = None
    title: str
    url: str
    text: str
    page: int | None = None
    score: float | None = None
    verification_status: str = "TODO-VERIFY"


class RetrieveRequest(BaseModel):
    query: str
    source_id: str | None = None
    top_k: int = Field(default=3, ge=1, le=20)
    min_score: float | None = Field(default=None, ge=0.0, le=1.0)
    include_unverified: bool = False


class RetrieveResponse(BaseModel):
    passages: list[Passage] = Field(default_factory=list)
    embedding_provider: str
    latency_ms: float = 0.0


class CorpusStatusResponse(BaseModel):
    manifest_sources: int
    verified_sources: int
    todo_verify_sources: int
    indexed_chunks: int
    embedding_provider: str


class ExtractRequest(BaseModel):
    transcript: str
    language: str = "en"
    expected_fact_key: str | None = None


class ExtractResponse(BaseModel):
    facts: dict[str, FactValue] = Field(default_factory=dict)
    unclear: list[str] = Field(default_factory=list)
    flags: dict[str, bool] = Field(default_factory=dict)
    detected_language: str = "en"
    provider_mode: str = "mock"
    latency_ms: float = 0.0
    input_tokens: int = 0
    output_tokens: int = 0


class ExplainRequest(BaseModel):
    requirement_id: str
    status: Literal["APPLICABLE", "CONDITIONAL", "INAPPLICABLE", "UNRESOLVED"]
    reason: str
    language: str = "en"
    passages: list[Passage] = Field(default_factory=list)


class ExplainResponse(BaseModel):
    explanation: str
    citations: list[Citation] = Field(default_factory=list)
    unverified_citations: list[str] = Field(default_factory=list)
    citation_coverage: float = Field(default=0.0, ge=0.0, le=1.0)
    grounded: bool
    refused: bool = False
    escalate: bool = False
    disclaimer: str
    latency_ms: float = 0.0


class GuardRequest(BaseModel):
    text: str
    language: str = "en"


class GuardResponse(BaseModel):
    allowed: bool
    category: Literal["IN_SCOPE", "OUT_OF_SCOPE", "APPROVAL_CLAIM"]
    reply: str
    escalate: bool = False
    disclaimer: str


class AsrResponse(BaseModel):
    transcript: str
    language: str
    confidence: float = Field(ge=0.0, le=1.0)
    low_confidence: bool = False
    vocab_boost_applied: bool = False
    provider: str
    latency_ms: float = 0.0


class TtsRequest(BaseModel):
    text: str
    language: str = "en"
    slow: bool = False


class TtsResponse(BaseModel):
    provider: str
    audio_base64: str | None = None
    mime_type: str | None = None
    speech_rate: float = 1.0
    fallback_browser_tts: bool = True
    caption: str
    latency_ms: float = 0.0


class DocumentExtractResponse(BaseModel):
    doc_type: str
    fields: dict[str, FactValue] = Field(default_factory=dict)
    masked_identifiers: dict[str, str] = Field(default_factory=dict)
    warnings: list[str] = Field(default_factory=list)
    provider_mode: str = "mock"
