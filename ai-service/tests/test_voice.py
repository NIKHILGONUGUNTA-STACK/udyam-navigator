"""Phase 4 voice pipeline tests (vocab boost, Indic numbers, audio validation, TTS, WS streaming)."""

from __future__ import annotations

from fastapi.testclient import TestClient

from app.main import app
from app.number_normalizer import extract_inr_amounts, parse_single_inr_amount
from app.voice_vocab import build_vocab_prompt

client = TestClient(app)


def test_vocab_prompt_includes_domain_terms_by_language() -> None:
    en_prompt = build_vocab_prompt("en")
    hi_prompt = build_vocab_prompt("hi-en")
    te_prompt = build_vocab_prompt("te-en")
    assert "Udyam" in en_prompt and "GSTIN" in en_prompt and "plant and machinery" in en_prompt
    assert "करोड़" in hi_prompt and "उद्यम" in hi_prompt
    assert "కోట్లు" in te_prompt and "ఉద్యమ్" in te_prompt


def test_number_normalizer_devanagari_telugu_and_indian_commas() -> None:
    assert parse_single_inr_amount("₹1,40,00,000") == 14_000_000
    assert parse_single_inr_amount("10,00,00,000") == 100_000_000
    assert parse_single_inr_amount("dedh crore") == 15_000_000
    assert parse_single_inr_amount("dhai crore") == 25_000_000
    assert parse_single_inr_amount("8 करोड़ 50 लाख") == 85_000_000
    assert parse_single_inr_amount("1 కోటి 40 లక్షలు") == 14_000_000
    assert parse_single_inr_amount("rendu kotlu") == 20_000_000
    assert extract_inr_amounts("turnover 8 crore, investment 1 crore") == [80_000_000, 10_000_000]


def test_asr_transcribe_validates_mime_and_empty_payload() -> None:
    bad_mime = client.post(
        "/asr/transcribe",
        files={"audio": ("bad.txt", b"not audio", "text/plain")},
        data={"language": "te-en"},
    )
    assert bad_mime.status_code == 415

    empty = client.post(
        "/asr/transcribe",
        files={"audio": ("empty.webm", b"", "audio/webm")},
        data={"language": "te-en"},
    )
    assert empty.status_code == 400

    ok = client.post(
        "/asr/transcribe",
        files={"audio": ("clip.webm", b"\x1a\x45\xdf\xa3mockbytes", "audio/webm")},
        data={"language": "te-en"},
    )
    assert ok.status_code == 200
    body = ok.json()
    assert body["provider"] == "mock"
    assert body["low_confidence"] is True
    assert body["vocab_boost_applied"] is True


def test_tts_synthesize_supports_slow_rate() -> None:
    normal = client.post("/tts/synthesize", json={"text": "Turnover ₹14 crore.", "language": "en"})
    assert normal.status_code == 200
    assert normal.json()["speech_rate"] == 1.0
    assert normal.json()["fallback_browser_tts"] is True

    slow = client.post(
        "/tts/synthesize",
        json={"text": "Turnover ₹14 crore.", "language": "te", "slow": True},
    )
    assert slow.status_code == 200
    assert slow.json()["speech_rate"] == 0.75
    assert slow.json()["caption"] == "Turnover ₹14 crore."


def test_ws_asr_streaming_roundtrip() -> None:
    with client.websocket_connect("/ws/asr") as ws:
        ws.send_json({"language": "te-en"})
        ws.send_bytes(b"\x01\x02\x03\x04")
        partial = ws.receive_json()
        assert partial["type"] == "partial"
        assert partial["bytes_received"] == 4
        assert partial["language"] == "te-en"

        ws.send_json({"event": "end"})
        final = ws.receive_json()
        assert final["type"] == "final"
        assert final["provider"] == "mock"
        assert final["low_confidence"] is True
        assert final["vocab_boost_applied"] is True
