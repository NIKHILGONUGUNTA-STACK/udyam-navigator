"""Swappable ASR and TTS adapter interfaces (Section 5.2, 6, & OI-09).

Adapters fail closed when a live provider is requested without credentials/implementation —
never silently substituting mock responses in live mode.
"""

from __future__ import annotations

import time
from abc import ABC, abstractmethod

from app.schemas import AsrResponse, TtsResponse
from app.voice_vocab import build_vocab_prompt

ALLOWED_AUDIO_MIME_PREFIXES = (
    "audio/",
    "video/webm",  # Chrome MediaRecorder sometimes tags webm audio as video/webm
    "application/octet-stream",
)


class ASRAdapter(ABC):
    provider_name: str

    @abstractmethod
    async def transcribe(
        self,
        audio_bytes: bytes,
        language_hint: str | None = None,
        min_confidence: float = 0.70,
    ) -> AsrResponse:
        raise NotImplementedError


class TTSAdapter(ABC):
    provider_name: str

    @abstractmethod
    async def synthesize(
        self,
        text: str,
        language: str = "en",
        slow: bool = False,
    ) -> TtsResponse:
        raise NotImplementedError


class MockASRAdapter(ASRAdapter):
    provider_name = "mock"

    async def transcribe(
        self,
        audio_bytes: bytes,
        language_hint: str | None = None,
        min_confidence: float = 0.70,
    ) -> AsrResponse:
        started = time.perf_counter()
        _ = build_vocab_prompt(language_hint)
        elapsed_ms = (time.perf_counter() - started) * 1000.0
        return AsrResponse(
            transcript="",
            language=language_hint or "en",
            confidence=0.0,
            low_confidence=True,
            vocab_boost_applied=True,
            provider=self.provider_name,
            latency_ms=round(elapsed_ms, 3),
        )


class MockTTSAdapter(TTSAdapter):
    provider_name = "mock"

    async def synthesize(
        self,
        text: str,
        language: str = "en",
        slow: bool = False,
    ) -> TtsResponse:
        started = time.perf_counter()
        rate = 0.75 if slow else 1.0
        elapsed_ms = (time.perf_counter() - started) * 1000.0
        return TtsResponse(
            provider=self.provider_name,
            audio_base64=None,
            mime_type=None,
            speech_rate=rate,
            fallback_browser_tts=True,
            caption=text,
            latency_ms=round(elapsed_ms, 3),
        )


def build_asr_adapter(provider: str) -> ASRAdapter:
    if provider == "mock":
        return MockASRAdapter()
    raise NotImplementedError(
        f"ASR provider '{provider}' is not configured yet (see docs/open-items.md OI-09). "
        "Provide credentials and wire the adapter before setting ASR_PROVIDER to a live provider."
    )


def build_tts_adapter(provider: str) -> TTSAdapter:
    if provider in ("mock", "browser"):
        return MockTTSAdapter()
    raise NotImplementedError(
        f"TTS provider '{provider}' is not configured yet (see docs/open-items.md OI-09). "
        "Provide credentials and wire the adapter before setting TTS_PROVIDER to a live provider."
    )
