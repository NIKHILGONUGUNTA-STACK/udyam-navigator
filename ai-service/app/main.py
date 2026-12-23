from __future__ import annotations

import logging
import re
import time
from pathlib import Path
from typing import Annotated, Any

from fastapi import FastAPI, File, Form, HTTPException, UploadFile, WebSocket, WebSocketDisconnect

from app.adapters import ALLOWED_AUDIO_MIME_PREFIXES, build_asr_adapter, build_tts_adapter
from app.config import settings
from app.corpus_ingest import load_manifest
from app.embeddings import build_embedding_adapter
from app.masking import scrub_log_text
from app.number_normalizer import extract_inr_amounts
from app.prompts import MANDATORY_DISCLAIMER
from app.retrieval import PassageStore, PgVectorPassageStore
from app.schemas import (
    AsrResponse,
    Citation,
    CorpusStatusResponse,
    DocumentExtractResponse,
    ExplainRequest,
    ExplainResponse,
    ExtractRequest,
    ExtractResponse,
    FactValue,
    GuardRequest,
    GuardResponse,
    Passage,
    RetrieveRequest,
    RetrieveResponse,
    TtsRequest,
    TtsResponse,
)

logging.basicConfig(level=settings.log_level, format="%(asctime)s %(levelname)s %(message)s")
logger = logging.getLogger("udyam-ai-service")

app = FastAPI(
    title="Udyam Navigator — AI Service",
    version="0.1.0",
    description=(
        "Stateless wrappers for ASR, fact extraction, document OCR, retrieval, grounded "
        "explanations, scope guard, and TTS. Never decides pathway or eligibility."
    ),
)

_APPROVAL_RE = re.compile(
    r"\b("
    r"am i approved|i(?:'m| am) approved|so i(?:'m| am) (?:approved|registered|certified)"
    r"|is (?:it|this|my (?:registration|application|udyam|business)) approved"
    r"|will (?:it|this|my (?:registration|application|udyam)) (?:be|get) approved"
    r"|you approved|guaranteed?|approval guarantee|certif(?:y|ied|icate of approval)"
    r")\b",
    re.IGNORECASE,
)
_OUT_OF_SCOPE_RE = re.compile(
    r"\b(loan|mudra|subsidy|gst filing|income tax|sales order|marketing|other scheme|penalt(?:y|ies)|legal advice)\b",
    re.IGNORECASE,
)


def _detect_language(text: str, hint: str) -> str:
    if re.search(r"[\u0C00-\u0C7F]", text):
        return "te"
    if re.search(r"[\u0900-\u097F]", text):
        return "hi"
    lower = text.lower()
    if any(w in lower for w in ("nenu", "chestunnanu", "undi", "pathi", "lakshalu")):
        return "te-en"
    if any(w in lower for w in ("mera", "hamara", "hai", "karod", "chaar", "ek crore")):
        return "hi-en"
    return hint or "en"


def _guided_extract(expected_key: str | None, lower: str, facts: dict[str, FactValue]) -> None:
    """Map short single-question clarification answers when expected_fact_key is supplied."""
    if not expected_key or expected_key in facts:
        return
    yes_re = re.compile(r"\b(yes|yeah|yep|correct|right|haan|ha|avunu|undi|have)\b", re.IGNORECASE)
    no_re = re.compile(r"\b(no|nope|none|nahi|ledu|don't|do not|never)\b", re.IGNORECASE)

    if expected_key == "existing_registration_status":
        if no_re.search(lower) and not re.search(r"\b(uam|em-?ii|em2|udyam)\b", lower):
            facts[expected_key] = FactValue(value="none", source="voice", confidence=0.85, confirmed=False)
        elif re.search(r"\b(not sure|don't know|unknown|unsure)\b", lower):
            facts[expected_key] = FactValue(value="unknown", source="voice", confidence=0.75, confirmed=False)
    elif expected_key == "entity_type":
        for val, pat in (
            ("proprietorship", r"\b(proprietor|sole|individual|single owner)\b"),
            ("partnership", r"\b(partnership|partner)\b"),
            ("huf", r"\b(huf|hindu undivided)\b"),
            ("llp", r"\b(llp|limited liability partnership)\b"),
            ("company", r"\b(company|pvt|private limited|public limited|opc)\b"),
            ("cooperative", r"\b(cooperative|co-?op|society)\b"),
            ("trust", r"\b(trust)\b"),
        ):
            if re.search(pat, lower):
                facts[expected_key] = FactValue(value=val, source="voice", confidence=0.85, confirmed=False)
                break
    elif expected_key in ("has_pan", "has_gstin"):
        if re.search(r"\b(not sure|don't know|unknown|unsure)\b", lower):
            facts[expected_key] = FactValue(value="unknown", source="voice", confidence=0.75, confirmed=False)
        elif no_re.search(lower):
            facts[expected_key] = FactValue(value="false", source="voice", confidence=0.85, confirmed=False)
        elif yes_re.search(lower):
            facts[expected_key] = FactValue(value="true", source="voice", confidence=0.85, confirmed=False)
    elif expected_key == "signatory_mobile_linked_to_aadhaar":
        if re.search(r"\b(not sure|don't know|unknown|unsure)\b", lower):
            facts[expected_key] = FactValue(value="unknown", source="voice", confidence=0.75, confirmed=False)
        elif no_re.search(lower):
            facts[expected_key] = FactValue(value="no", source="voice", confidence=0.85, confirmed=False)
        elif yes_re.search(lower):
            facts[expected_key] = FactValue(value="yes", source="voice", confidence=0.85, confirmed=False)
    elif expected_key == "is_informal":
        if no_re.search(lower):
            facts[expected_key] = FactValue(value=False, source="voice", confidence=0.85, confirmed=False)
        elif yes_re.search(lower):
            facts[expected_key] = FactValue(value=True, source="voice", confidence=0.85, confirmed=False)
    elif expected_key in ("turnover_inr", "investment_inr"):
        amounts = extract_inr_amounts(lower)
        if amounts:
            facts[expected_key] = FactValue(value=amounts[0], source="voice", confidence=0.88, confirmed=False)


def _heuristic_extract(transcript: str, language: str, expected_fact_key: str | None = None) -> ExtractResponse:
    """Offline deterministic stub used when AI_PROVIDER_MODE=mock. Never decides eligibility."""
    started = time.perf_counter()
    lower = transcript.lower()
    facts: dict[str, FactValue] = {}
    unclear: list[str] = []
    flags: dict[str, bool] = {}

    # Named financial fields: split into short clauses so word-only Indic amounts
    # (e.g. "ek crore chaar lakh") never bleed into the next field's digits.
    clauses = re.split(r"[,;]+|\band\b|\bmariyu\b|\baur\b", lower)
    for key, keywords in (
        ("turnover_inr", ("turnover", "sales")),
        ("investment_inr", ("investment", "plant", "equipment")),
    ):
        for clause in clauses:
            if any(re.search(rf"\b{kw}\b", clause) for kw in keywords):
                amounts = extract_inr_amounts(clause)
                if amounts:
                    facts[key] = FactValue(
                        value=amounts[0],
                        source="voice",
                        confidence=0.88,
                        confirmed=False,
                    )
                    break

    if re.search(r"\b(don't have pan|no pan|without pan|pan not available)\b", lower):
        facts["has_pan"] = FactValue(value="false", source="voice", confidence=0.85, confirmed=False)
    elif re.search(r"\b(have pan|has pan|my pan)\b", lower):
        facts["has_pan"] = FactValue(value="true", source="voice", confidence=0.85, confirmed=False)

    if re.search(r"\b(already have udyam|already registered|existing udyam)\b", lower):
        facts["existing_registration_status"] = FactValue(
            value="udyam", source="voice", confidence=0.85, confirmed=False
        )
    elif re.search(r"\b(uam|udyog aadhaar|udyog aadhar)\b", lower):
        facts["existing_registration_status"] = FactValue(
            value="uam", source="voice", confidence=0.85, confirmed=False
        )
    elif re.search(r"\b(em-?ii|em2)\b", lower):
        facts["existing_registration_status"] = FactValue(
            value="em2", source="voice", confidence=0.85, confirmed=False
        )

    if re.search(r"\b(garment shop|shop|retail|wholesale|trading)\b", lower):
        facts["activity_type"] = FactValue(
            value="trading", source="voice", confidence=0.75, confirmed=False
        )
    elif re.search(r"\b(factory|manufactur|workshop|stitching unit)\b", lower):
        facts["activity_type"] = FactValue(
            value="manufacturing", source="voice", confidence=0.80, confirmed=False
        )
    elif re.search(r"\b(service|salon|repair|consult)\b", lower):
        facts["activity_type"] = FactValue(
            value="services", source="voice", confidence=0.80, confirmed=False
        )

    if re.search(r"\b(counts? as equipment|count as machinery|not sure.{0,25}machine|unsure.{0,25}asset)\b", lower):
        flags["ambiguity_equipment_inclusion"] = True
        unclear.append("investment_inr")

    _guided_extract(expected_fact_key, lower, facts)

    elapsed_ms = (time.perf_counter() - started) * 1000.0
    return ExtractResponse(
        facts=facts,
        unclear=unclear,
        flags=flags,
        detected_language=_detect_language(transcript, language),
        provider_mode="mock",
        latency_ms=round(elapsed_ms, 3),
    )


_BRACKET_CITE_RE = re.compile(r"\[([A-Za-z0-9._-]+)\]")


def _get_passage_store() -> PassageStore:
    embedder = build_embedding_adapter(settings.embedding_provider, settings.embedding_dimension)
    return PgVectorPassageStore(settings.pg_dsn, embedder)


def validate_explanation_citations(
    explanation_text: str,
    supplied_passages: list[Passage],
) -> tuple[list[Citation], list[str], float]:
    """Verify every [PASSAGE_ID] cited in explanation text exists in supplied_passages.

    Returns (valid_citations, rejected_ids, citation_coverage).
    """
    by_id = {p.id: p for p in supplied_passages}
    cited_ids = _BRACKET_CITE_RE.findall(explanation_text or "")
    valid: list[Citation] = []
    rejected: list[str] = []
    seen_valid: set[str] = set()
    for cid in cited_ids:
        if cid in by_id:
            if cid not in seen_valid:
                p = by_id[cid]
                valid.append(Citation(passage_id=p.id, title=p.title, url=p.url, page=p.page))
                seen_valid.add(cid)
        else:
            rejected.append(cid)
    coverage = 0.0 if not cited_ids else round((len(cited_ids) - len(rejected)) / len(cited_ids), 4)
    return valid, rejected, coverage


@app.get("/health")
async def health() -> dict[str, Any]:
    return {
        "status": "ok",
        "service": "ai-service",
        "provider_mode": settings.ai_provider_mode,
        "embedding_provider": settings.embedding_provider,
        "asr_provider": settings.asr_provider,
        "tts_provider": settings.tts_provider,
    }


@app.get("/corpus/status", response_model=CorpusStatusResponse)
async def corpus_status() -> CorpusStatusResponse:
    manifest_sources = 0
    verified = 0
    todo = 0
    try:
        manifest = load_manifest(Path(settings.corpus_dir))
        sources = manifest.get("sources", [])
        manifest_sources = len(sources)
        verified = sum(1 for s in sources if s.get("verification_status") == "VERIFIED")
        todo = manifest_sources - verified
    except FileNotFoundError:
        pass
    store = _get_passage_store()
    return CorpusStatusResponse(
        manifest_sources=manifest_sources,
        verified_sources=verified,
        todo_verify_sources=todo,
        indexed_chunks=store.chunk_count(),
        embedding_provider=settings.embedding_provider,
    )


@app.post("/retrieve", response_model=RetrieveResponse)
async def retrieve_passages(req: RetrieveRequest) -> RetrieveResponse:
    started = time.perf_counter()
    min_score = settings.retrieval_min_score if req.min_score is None else req.min_score
    store = _get_passage_store()
    hits = store.retrieve(
        query=req.query,
        top_k=req.top_k,
        min_score=min_score,
        source_id=req.source_id,
        include_unverified=req.include_unverified,
    )
    elapsed_ms = (time.perf_counter() - started) * 1000.0
    return RetrieveResponse(
        passages=[
            Passage(
                id=h.id,
                source_id=h.source_id,
                title=h.title,
                url=h.url,
                text=h.text,
                page=h.page,
                score=h.score,
                verification_status=h.verification_status,
            )
            for h in hits
        ],
        embedding_provider=settings.embedding_provider,
        latency_ms=round(elapsed_ms, 3),
    )


@app.post("/extract", response_model=ExtractResponse)
async def extract_facts(req: ExtractRequest) -> ExtractResponse:
    logger.info("extract language=%s expected=%s text=%s", req.language, req.expected_fact_key, scrub_log_text(req.transcript)[:120])
    if settings.ai_provider_mode == "mock":
        return _heuristic_extract(req.transcript, req.language, req.expected_fact_key)
    raise NotImplementedError(
        "Live LLM extraction requires ANTHROPIC_API_KEY and pinned model IDs (OI-10)."
    )


@app.post("/explain", response_model=ExplainResponse)
async def explain_requirement(req: ExplainRequest) -> ExplainResponse:
    started = time.perf_counter()
    # Hard safety invariant (Section 0 Rule 1 & Section 7): refuse when no passages retrieved.
    if not req.passages:
        elapsed_ms = (time.perf_counter() - started) * 1000.0
        return ExplainResponse(
            explanation=(
                "I cannot confirm this requirement because no official supporting passage was "
                "retrieved. Please check the official Udyam portal or escalate to a human helper / DIC."
            ),
            citations=[],
            grounded=False,
            refused=True,
            escalate=True,
            disclaimer=MANDATORY_DISCLAIMER,
            latency_ms=round(elapsed_ms, 3),
        )

    citations = [
        Citation(passage_id=p.id, title=p.title, url=p.url, page=p.page)
        for p in req.passages
    ]
    if settings.ai_provider_mode == "mock":
        # Replace square brackets inside source snippets so legal markers like [1] never collide
        # with our [PASSAGE_ID] citation validator.
        snippets = " ".join(
            f'"{p.text[:220].replace("[", "(").replace("]", ")").strip()}" [{p.id}]'
            for p in req.passages
        )
        explanation = (
            f"Requirement {req.requirement_id} is marked {req.status} ({req.reason}). "
            f"Supporting official text: {snippets}."
        )
        citations, rejected, coverage = validate_explanation_citations(explanation, req.passages)
        if not citations or rejected:
            elapsed_ms = (time.perf_counter() - started) * 1000.0
            return ExplainResponse(
                explanation=(
                    "I cannot confirm this requirement because citations could not be verified "
                    "against retrieved official passages. Please escalate to a human helper / DIC."
                ),
                citations=[],
                unverified_citations=[],
                citation_coverage=coverage,
                grounded=False,
                refused=True,
                escalate=True,
                disclaimer=MANDATORY_DISCLAIMER,
                latency_ms=round(elapsed_ms, 3),
            )
        unverified = [
            p.id
            for p in req.passages
            if p.verification_status != "VERIFIED" or "TODO-VERIFY" in (p.url or "")
        ]
        elapsed_ms = (time.perf_counter() - started) * 1000.0
        return ExplainResponse(
            explanation=explanation,
            citations=citations,
            unverified_citations=unverified,
            citation_coverage=coverage,
            grounded=True,
            refused=False,
            escalate=False,
            disclaimer=MANDATORY_DISCLAIMER,
            latency_ms=round(elapsed_ms, 3),
        )
    raise NotImplementedError(
        "Live grounded explanation requires ANTHROPIC_API_KEY and pinned model IDs (OI-10)."
    )


@app.post("/guard", response_model=GuardResponse)
async def guard_check(req: GuardRequest) -> GuardResponse:
    if _APPROVAL_RE.search(req.text):
        return GuardResponse(
            allowed=False,
            category="APPROVAL_CLAIM",
            reply=(
                "No — this is a guidance draft only, not an approval, certification, or filing. "
                "Please confirm details on the official Udyam portal."
            ),
            escalate=True,
            disclaimer=MANDATORY_DISCLAIMER,
        )
    if _OUT_OF_SCOPE_RE.search(req.text):
        return GuardResponse(
            allowed=False,
            category="OUT_OF_SCOPE",
            reply=(
                "This tool covers only Udyam registration guidance, so I can't answer that — "
                "would you like me to prepare an escalation note?"
            ),
            escalate=True,
            disclaimer=MANDATORY_DISCLAIMER,
        )
    return GuardResponse(
        allowed=True,
        category="IN_SCOPE",
        reply="",
        escalate=False,
        disclaimer=MANDATORY_DISCLAIMER,
    )


@app.post("/documents/extract", response_model=DocumentExtractResponse)
async def extract_document(
    file: Annotated[UploadFile, File()],
    doc_type: Annotated[str, Form()] = "unknown",
) -> DocumentExtractResponse:
    # Phase 2 will wire vision LLM / OCR on synthetic documents only.
    _ = await file.read()
    return DocumentExtractResponse(
        doc_type=doc_type,
        fields={},
        masked_identifiers={},
        warnings=[
            "Document OCR/vision extraction is a Phase 2 stub in mock mode. Use synthetic documents only."
        ],
        provider_mode=settings.ai_provider_mode,
    )


@app.post("/asr/transcribe", response_model=AsrResponse)
async def asr_transcribe(
    audio: Annotated[UploadFile, File()],
    language: Annotated[str | None, Form()] = None,
) -> AsrResponse:
    content_type = (audio.content_type or "application/octet-stream").lower()
    if not any(content_type.startswith(prefix) for prefix in ALLOWED_AUDIO_MIME_PREFIXES):
        raise HTTPException(
            status_code=415,
            detail=f"Unsupported audio content type: {content_type}",
        )
    data = await audio.read()
    if not data:
        raise HTTPException(status_code=400, detail="Audio payload is empty")
    if len(data) > settings.max_audio_bytes:
        raise HTTPException(
            status_code=413,
            detail=f"Audio payload exceeds limit of {settings.max_audio_bytes} bytes",
        )
    adapter = build_asr_adapter(settings.asr_provider)
    return await adapter.transcribe(
        data,
        language_hint=language,
        min_confidence=settings.asr_min_confidence,
    )


@app.post("/tts/synthesize", response_model=TtsResponse)
async def tts_synthesize(req: TtsRequest) -> TtsResponse:
    adapter = build_tts_adapter(settings.tts_provider)
    return await adapter.synthesize(req.text, language=req.language, slow=req.slow)


@app.websocket("/ws/asr")
async def asr_stream(ws: WebSocket) -> None:
    """Streaming ASR WebSocket contract (Section 5.2 & 6.1).

    Clients send optional JSON control frame {"language": "te-en"} followed by binary
    audio chunks, and {"event": "end"} to finalize. Emits partial/final JSON frames with
    confidence, low_confidence, provider, and latency_ms.
    """
    await ws.accept()
    adapter = build_asr_adapter(settings.asr_provider)
    language_hint: str | None = None
    buffer = bytearray()
    try:
        while True:
            msg = await ws.receive()
            if msg.get("type") == "websocket.disconnect":
                break
            if msg.get("bytes"):
                chunk = msg["bytes"]
                if len(buffer) + len(chunk) > settings.max_audio_bytes:
                    await ws.send_json({"type": "error", "detail": "Audio stream exceeds size limit"})
                    break
                buffer.extend(chunk)
                await ws.send_json({
                    "type": "partial",
                    "bytes_received": len(buffer),
                    "language": language_hint or "en",
                    "provider": adapter.provider_name,
                })
            elif msg.get("text"):
                import json

                try:
                    ctrl = json.loads(msg["text"])
                except json.JSONDecodeError:
                    await ws.send_json({"type": "error", "detail": "Invalid JSON control frame"})
                    continue
                if "language" in ctrl:
                    language_hint = str(ctrl["language"])
                if ctrl.get("event") == "end":
                    result = await adapter.transcribe(
                        bytes(buffer),
                        language_hint=language_hint,
                        min_confidence=settings.asr_min_confidence,
                    )
                    await ws.send_json({"type": "final", **result.model_dump()})
                    buffer.clear()
    except WebSocketDisconnect:
        return
