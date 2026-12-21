from __future__ import annotations

import logging
import re
import time
from typing import Annotated, Any

from fastapi import FastAPI, File, Form, UploadFile

from app.adapters import build_asr_adapter, build_tts_adapter
from app.config import settings
from app.masking import scrub_log_text
from app.number_normalizer import extract_inr_amounts
from app.prompts import MANDATORY_DISCLAIMER
from app.schemas import (
    AsrResponse,
    Citation,
    DocumentExtractResponse,
    ExplainRequest,
    ExplainResponse,
    ExtractRequest,
    ExtractResponse,
    FactValue,
    GuardRequest,
    GuardResponse,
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
    r"\b(am i approved|i'm approved|is it approved|will it be approved|guaranteed|certif(?:y|ied))\b",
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


def _heuristic_extract(transcript: str, language: str) -> ExtractResponse:
    """Offline deterministic stub used when AI_PROVIDER_MODE=mock. Never decides eligibility."""
    started = time.perf_counter()
    lower = transcript.lower()
    facts: dict[str, FactValue] = {}
    unclear: list[str] = []
    flags: dict[str, bool] = {}

    # Named financial fields: look for keyword window before/after INR amounts.
    for key, patterns in (
        ("turnover_inr", (r"turnover\D{0,25}", r"sales\D{0,25}")),
        ("investment_inr", (r"investment\D{0,25}", r"plant\D{0,35}", r"equipment\D{0,25}")),
    ):
        for pat in patterns:
            m = re.search(pat + r"(\d[\d\.\s]*(?:crores?|cr\.?|lakhs?|lacs?|lakshalu|karod|karor)?|\w+\s+(?:crores?|cr\.?|lakhs?|lacs?|lakshalu)(?:\s+\w+\s+(?:lakhs?|lacs?))?)", lower)
            if m:
                amounts = extract_inr_amounts(m.group(0))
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

    elapsed_ms = (time.perf_counter() - started) * 1000.0
    return ExtractResponse(
        facts=facts,
        unclear=unclear,
        flags=flags,
        detected_language=_detect_language(transcript, language),
        provider_mode="mock",
        latency_ms=round(elapsed_ms, 3),
    )


@app.get("/health")
async def health() -> dict[str, Any]:
    return {
        "status": "ok",
        "service": "ai-service",
        "provider_mode": settings.ai_provider_mode,
        "asr_provider": settings.asr_provider,
        "tts_provider": settings.tts_provider,
    }


@app.post("/extract", response_model=ExtractResponse)
async def extract_facts(req: ExtractRequest) -> ExtractResponse:
    logger.info("extract language=%s text=%s", req.language, scrub_log_text(req.transcript)[:120])
    if settings.ai_provider_mode == "mock":
        return _heuristic_extract(req.transcript, req.language)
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
        cited_ids = ", ".join(p.id for p in req.passages)
        elapsed_ms = (time.perf_counter() - started) * 1000.0
        return ExplainResponse(
            explanation=(
                f"Requirement {req.requirement_id} is marked {req.status}: {req.reason} "
                f"(Sources: {cited_ids})."
            ),
            citations=citations,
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
    adapter = build_asr_adapter(settings.asr_provider)
    data = await audio.read()
    return await adapter.transcribe(data, language_hint=language)


@app.post("/tts/synthesize", response_model=TtsResponse)
async def tts_synthesize(req: TtsRequest) -> TtsResponse:
    adapter = build_tts_adapter(settings.tts_provider)
    return await adapter.synthesize(req.text, language=req.language)
