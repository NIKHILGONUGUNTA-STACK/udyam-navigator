"""Swappable ASR and TTS adapter interfaces (Section 5.2 & OI-09)."""

from __future__ import annotations

from abc import ABC, abstractmethod

from app.schemas import AsrResponse, TtsResponse


class ASRAdapter(ABC):
    provider_name: str

    @abstractmethod
    async def transcribe(self, audio_bytes: bytes, language_hint: str | None = None) -> AsrResponse:
        raise NotImplementedError


class TTSAdapter(ABC):
    provider_name: str

    @abstractmethod
    async def synthesize(self, text: str, language: str = "en") -> TtsResponse:
        raise NotImplementedError


class MockASRAdapter(ASRAdapter):
    provider_name = "mock"

    async def transcribe(self, audio_bytes: bytes, language_hint: str | None = None) -> AsrResponse:
        return AsrResponse(
            transcript="",
            language=language_hint or "en",
            confidence=0.0,
            provider=self.provider_name,
            latency_ms=0.0,
        )


class MockTTSAdapter(TTSAdapter):
    provider_name = "mock"

    async def synthesize(self, text: str, language: str = "en") -> TtsResponse:
        return TtsResponse(
            provider=self.provider_name,
            audio_base64=None,
            mime_type=None,
            fallback_browser_tts=True,
            caption=text,
        )


def build_asr_adapter(provider: str) -> ASRAdapter:
    if provider == "mock":
        return MockASRAdapter()
    raise NotImplementedError(
        f"ASR provider '{provider}' is not wired yet (see docs/open-items.md OI-09). "
        "Set ASR_PROVIDER=mock for offline dev."
    )


def build_tts_adapter(provider: str) -> TTSAdapter:
    if provider == "mock" or provider == "browser":
        return MockTTSAdapter()
    raise NotImplementedError(
        f"TTS provider '{provider}' is not wired yet (see docs/open-items.md OI-09). "
        "Set TTS_PROVIDER=mock for offline dev."
    )
