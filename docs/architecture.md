# Architecture

## 1. High-Level Topology

```text
[React 18 PWA (web)]
        |  HTTP/JSON + WebSocket (audio)
        v
[Core API: Spring Boot 3 / Java 21 (core-api)]  <--->  [PostgreSQL 16 + pgvector]
        |  Internal HTTP/JSON (stateless)
        v
[AI Service: Python / FastAPI (ai-service)]
   +-- ASR adapter (mock | bhashini | ai4bharat | whisper)
   +-- Fact extraction (LLM -> validated Pydantic JSON)
   +-- Document extraction (vision LLM / OCR -> masked fields + confidence)
   +-- Retrieval (pgvector embeddings over official corpus)
   +-- Explanation generation (grounded strictly in retrieved passages)
   +-- Scope/approval guard
   +-- TTS adapter (mock | browser | bhashini)
```

## 2. Separation of Responsibilities

| Component | Owns | Must Never Do |
| --- | --- | --- |
| **core-api** | Sessions, workflow state machine, YAML-driven deterministic rules engine, requirement tagging, checklist, mock draft, escalation handoff, immutable audit trail, PDF/JSON decision-pack export, PII masking in logs | Call an LLM to pick a pathway/category/status; submit to any real government portal; imply approval |
| **ai-service** | Stateless speech-to-text, Indic number normalization, fact extraction, document OCR/extraction, corpus retrieval, grounded plain-language explanation, scope guard, TTS | Decide eligibility, pathway, category, or requirement status; invent regulatory facts; return unvalidated LLM JSON |
| **web** | Mobile-first voice-first UI (`en`, `hi`, `te`, code-mixed), live transcript, fact confirmation panel, rule trace, checklist, mock draft preview, decision pack download, read-only audit timeline | Bypass confirmation for critical numeric facts; hide disclaimers; use colour alone for statuses |
| **rules/** | Versioned regulatory data (`udyam.yaml`, `requirements.yaml`, `questions.yaml`, `escalations.yaml`) with `source_url`, `source_title`, `effective_date` | Contain unflagged guesses (anything unverified must be `TODO-VERIFY`) |

## 3. Workflow State Machine

```text
STARTED -> COLLECTING_FACTS -> CONFIRMING -> EVALUATED -> EXPLAINED -> PACK_READY -> (DRAFTED | ESCALATED)
```

- Any fact update from `EVALUATED` onward transitions back to `CONFIRMING`, re-runs the deterministic engine, recomputes checklist/draft/escalations, and writes an immutable diff to the audit log.

## 4. Core API Endpoints

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/sessions` | Start a session (optional language) |
| `POST` | `/api/sessions/{id}/utterances` | Submit transcript or audio ref; returns extracted facts & next question |
| `POST` | `/api/sessions/{id}/documents` | Upload synthetic document; returns extracted fields with confidence |
| `PUT` | `/api/sessions/{id}/facts/{key}` | Confirm or correct a fact; triggers re-evaluation & audit diff |
| `GET` | `/api/sessions/{id}/evaluation` | Latest deterministic engine output with rule trace |
| `GET` | `/api/sessions/{id}/checklist` | Personalised document/info checklist |
| `POST` | `/api/sessions/{id}/draft` | Generate mock draft (`MOCK, NOT FILED`) or escalation note |
| `GET` | `/api/sessions/{id}/pack` | Export decision pack (`.pdf` or `.json`) |
| `GET` | `/api/sessions/{id}/audit` | Read-only immutable audit log |
| `POST` | `/api/profiles/import` | Import organizer-provided synthetic JSON/CSV profile |
| `GET` | `/api/health` | Health status |
| `GET` | `/api/rules/version` | Active rules version & effective date |

## 5. Privacy & Log Masking

- **Synthetic data only.** No real Aadhaar, PAN, bank account, or phone numbers.
- **Masking rule:** In logs and audit snapshots, mask identifiers to show at most the last 4 characters (e.g., `******1234`).
- **Aadhaar/OTP boundary:** Never collect, transmit, or store Aadhaar numbers or OTPs—only the boolean/tri-state fact `signatory_mobile_linked_to_aadhaar` (`yes | no | unknown`).

## 6. Swappable Journey Design

Pathways, thresholds, requirements, clarification questions, and escalation rules are loaded from `RULES_DIR` YAML files at startup. To swap in a different prescribed registration journey, supply a new YAML rule bundle and grounding corpus manifest without rewriting the core engine flow.

## 7. Design System Summary

Plain white, high-contrast WCAG AA interface (`#FFFFFF` background, `#1A1A2E` ink, `#555555` muted, `#BBBBBB` hairline borders, `#F2F2F2` surface). Status tags always combine color, text label, and glyph (`✓` APPLICABLE, `◐` CONDITIONAL, `–` INAPPLICABLE, `?` UNRESOLVED). Fonts: `Inter`, `Noto Sans Devanagari`, `Noto Sans Telugu`.
