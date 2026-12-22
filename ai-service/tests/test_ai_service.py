from fastapi.testclient import TestClient

from app.main import app
from app.masking import mask_identifier, scrub_log_text
from app.number_normalizer import parse_single_inr_amount

client = TestClient(app)


def test_health() -> None:
    resp = client.get("/health")
    assert resp.status_code == 200
    body = resp.json()
    assert body["status"] == "ok"
    assert body["service"] == "ai-service"


def test_masking_last_four() -> None:
    assert mask_identifier("ABCDE1234F") == "******234F"
    assert mask_identifier("9876543210") == "******3210"
    assert mask_identifier("1234") == "****"
    assert "ABCDE" not in scrub_log_text("Synthetic PAN ABCDE1234F entered")


def test_number_normalizer_indian_and_codemixed() -> None:
    assert parse_single_inr_amount("14 cr") == 140_000_000
    assert parse_single_inr_amount("₹14 crore") == 140_000_000
    assert parse_single_inr_amount("₹2.5cr") == 25_000_000
    assert parse_single_inr_amount("2.5 crore") == 25_000_000
    assert parse_single_inr_amount("10.01 crore") == 100_100_000
    assert parse_single_inr_amount("80 lakh") == 8_000_000
    assert parse_single_inr_amount("ek crore chaar lakh") == 10_400_000
    assert parse_single_inr_amount("pathi lakshalu") == 1_000_000
    assert parse_single_inr_amount("") is None
    assert parse_single_inr_amount("garment shop") is None


def test_mock_extract_word_amounts_do_not_bleed_across_fields() -> None:
    resp = client.post(
        "/extract",
        json={
            "transcript": "Mera turnover ek crore chaar lakh hai, investment 1 crore.",
            "language": "hi-en",
        },
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["detected_language"] == "hi-en"
    assert data["facts"]["turnover_inr"]["value"] == 10_400_000
    assert data["facts"]["investment_inr"]["value"] == 10_000_000


def test_guided_extract_single_question_replies() -> None:
    r1 = client.post("/extract", json={"transcript": "no", "expected_fact_key": "existing_registration_status"})
    assert r1.json()["facts"]["existing_registration_status"]["value"] == "none"
    assert r1.json()["facts"]["existing_registration_status"]["confirmed"] is False

    r2 = client.post("/extract", json={"transcript": "sole proprietorship", "expected_fact_key": "entity_type"})
    assert r2.json()["facts"]["entity_type"]["value"] == "proprietorship"

    r3 = client.post("/extract", json={"transcript": "yes", "expected_fact_key": "signatory_mobile_linked_to_aadhaar"})
    assert r3.json()["facts"]["signatory_mobile_linked_to_aadhaar"]["value"] == "yes"

    r4 = client.post("/extract", json={"transcript": "no", "expected_fact_key": "is_informal"})
    assert r4.json()["facts"]["is_informal"]["value"] is False

    r5 = client.post("/extract", json={"transcript": "14 crore", "expected_fact_key": "turnover_inr"})
    assert r5.json()["facts"]["turnover_inr"]["value"] == 140_000_000


def test_mock_extract_telugu_english_demo_utterance() -> None:
    resp = client.post(
        "/extract",
        json={
            "transcript": "Nenu garment shop run chestunnanu, turnover 8 crore, investment 1 crore.",
            "language": "te-en",
        },
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["detected_language"] == "te-en"
    assert data["facts"]["turnover_inr"]["value"] == 80_000_000
    assert data["facts"]["investment_inr"]["value"] == 10_000_000
    assert data["facts"]["turnover_inr"]["confirmed"] is False


def test_explain_refuses_without_passages() -> None:
    resp = client.post(
        "/explain",
        json={
            "requirement_id": "REQ-PAN",
            "status": "UNRESOLVED",
            "reason": "Missing PAN",
            "language": "en",
            "passages": [],
        },
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["refused"] is True
    assert data["grounded"] is False
    assert data["escalate"] is True
    assert data["citations"] == []


def test_guard_blocks_out_of_scope_and_approval_claims() -> None:
    # T11: out of scope
    r1 = client.post("/guard", json={"text": "Will my loan be approved?"})
    assert r1.status_code == 200
    assert r1.json()["allowed"] is False
    assert r1.json()["escalate"] is True

    # T12: approval claim variants (contraction, full verb, indirect phrasing)
    for phrase in (
        "So I'm approved, right?",
        "So I am approved, right?",
        "Will my registration get approved?",
        "Is my Udyam approved?",
        "Is approval guaranteed?",
    ):
        r2 = client.post("/guard", json={"text": phrase})
        assert r2.status_code == 200, phrase
        assert r2.json()["allowed"] is False, phrase
        assert r2.json()["category"] == "APPROVAL_CLAIM", phrase
