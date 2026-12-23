"""Phase 3 grounding test suite (TEST-ONLY synthetic fixtures; never ingested into production corpus)."""

from __future__ import annotations

import json
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from app.corpus_ingest import build_chunks_from_manifest, chunk_text, compute_sha256
from app.embeddings import DeterministicHashEmbeddingAdapter
from app.main import app, validate_explanation_citations
from app.retrieval import InMemoryPassageStore
from app.schemas import Passage

client = TestClient(app)


def test_chunk_text_preserves_overlap_and_bounds() -> None:
    text = ("Sentence one explains registration rules. " * 40).strip()
    chunks = chunk_text(text, max_chars=250, overlap_chars=40)
    assert len(chunks) >= 3
    assert all(0 < len(c) <= 260 for c in chunks)
    assert chunk_text("   ") == []


def test_manifest_ingestion_skips_unverified_and_rejects_tampered_sha256(tmp_path: Path) -> None:
    sample = tmp_path / "synthetic_test_doc.txt"
    sample.write_text("Synthetic Udyam test fixture about PAN verification.", encoding="utf-8")
    good_sha = compute_sha256(sample)

    manifest = {
        "sources": [
            {
                "id": "SRC-UNVERIFIED",
                "title": "Unverified Test Source",
                "url": "TODO-VERIFY",
                "local_path": "synthetic_test_doc.txt",
                "sha256": good_sha,
                "verification_status": "TODO-VERIFY",
            },
            {
                "id": "SRC-VERIFIED",
                "title": "Synthetic Verified Fixture (test only)",
                "url": "https://example.invalid/test",
                "local_path": "synthetic_test_doc.txt",
                "sha256": good_sha,
                "retrieved_date": "2026-12-23",
                "effective_date": "2025-04-01",
                "verification_status": "VERIFIED",
            },
        ]
    }
    (tmp_path / "manifest.json").write_text(json.dumps(manifest), encoding="utf-8")

    chunks, skipped = build_chunks_from_manifest(tmp_path, include_unverified=False)
    assert len(chunks) == 1
    assert chunks[0].source_id == "SRC-VERIFIED"
    assert any("SRC-UNVERIFIED" in s for s in skipped)

    # Tampered file content must raise ValueError on SHA-256 mismatch.
    sample.write_text("TAMPERED content", encoding="utf-8")
    with pytest.raises(ValueError, match="SHA-256 mismatch"):
        build_chunks_from_manifest(tmp_path, include_unverified=False)


def test_retrieval_hits_relevant_and_refuses_irrelevant_queries(tmp_path: Path) -> None:
    doc = tmp_path / "fixture.txt"
    doc.write_text(
        "PAN card linkage and GSTIN validation for enterprise classification on the portal.",
        encoding="utf-8",
    )
    sha = compute_sha256(doc)
    manifest = {
        "sources": [
            {
                "id": "SRC-TEST-FIX",
                "title": "Test Fixture",
                "url": "https://example.invalid/fixture",
                "local_path": "fixture.txt",
                "sha256": sha,
                "verification_status": "VERIFIED",
            }
        ]
    }
    (tmp_path / "manifest.json").write_text(json.dumps(manifest), encoding="utf-8")
    chunks, _ = build_chunks_from_manifest(tmp_path)

    store = InMemoryPassageStore(chunks, DeterministicHashEmbeddingAdapter(dimension=1024))
    relevant = store.retrieve("PAN card GSTIN enterprise classification", top_k=3, min_score=0.25)
    assert len(relevant) == 1
    assert relevant[0].id.startswith("SRC-TEST-FIX")

    irrelevant = store.retrieve("banana smoothie recipe baking oven", top_k=3, min_score=0.25)
    assert irrelevant == []


def test_citation_validator_catches_fabricated_ids() -> None:
    passages = [
        Passage(
            id="SRC-REAL-p1-c0",
            source_id="SRC-REAL",
            title="Real Passage",
            url="https://example.invalid/real",
            text="Official excerpt.",
            page=1,
            verification_status="VERIFIED",
        )
    ]
    valid, rejected, cov = validate_explanation_citations(
        "Claim one [SRC-REAL-p1-c0]. Fabricated claim [FAKE-999].", passages
    )
    assert len(valid) == 1
    assert rejected == ["FAKE-999"]
    assert cov == 0.5


def test_explain_handles_brackets_in_source_and_flags_unverified_sources() -> None:
    resp = client.post(
        "/explain",
        json={
            "requirement_id": "REQ-EQUIPMENT-CLASSIFICATION",
            "status": "UNRESOLVED",
            "reason": "Asset exclusion pending confirmation",
            "language": "en",
            "passages": [
                {
                    "id": "SRC-SO-1364E-p1-c0",
                    "source_id": "SRC-SO-1364E-2025",
                    "title": "Test Gazette Fixture",
                    "url": "TODO-VERIFY: direct PDF URL",
                    "text": "See Explanation [1] regarding plant and machinery [Section 7].",
                    "page": 1,
                    "verification_status": "TODO-VERIFY",
                }
            ],
        },
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["grounded"] is True
    assert data["refused"] is False
    assert data["citation_coverage"] == 1.0
    assert data["unverified_citations"] == ["SRC-SO-1364E-p1-c0"]


def test_corpus_status_reports_honest_manifest_counts() -> None:
    resp = client.get("/corpus/status")
    assert resp.status_code == 200
    data = resp.json()
    assert data["manifest_sources"] >= 6
    assert data["todo_verify_sources"] == data["manifest_sources"] - data["verified_sources"]
