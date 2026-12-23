# Udyam Navigator

> Speak your business, get the right Udyam pathway, a personalised checklist and a draft, with every decision explained and sourced.

Built for **EY Techathon 7.0 — Challenge III: AI for every business**.

**Mandatory Disclaimer:**

> Udyam Navigator is a guidance tool. It does not file applications, does not approve or certify anything, and its output is not legal advice. Please confirm details on the official Udyam portal or with the relevant authority. This draft is a MOCK and has not been submitted.

## Repository Layout

```text
udyam-navigator/
  README.md
  .env.example
  docker-compose.yml
  docs/
    build-brief.md       # Single source of truth specification (EY Techathon 7.0)
    architecture.md      # Service boundaries, data flow, state machine, masking rules
    open-items.md        # All TODO-VERIFY regulatory, provider, and organizer items
    eval-report.md       # Outcome, speech, baseline (B1/B2), and failed-case report template
    cost-model.md        # Per-session latency and unit-economics model template
  rules/
    udyam.yaml           # Versioned thresholds & pathways (no regulation hardcoded in code)
    requirements.yaml    # Requirement status rules (APPLICABLE/CONDITIONAL/INAPPLICABLE/UNRESOLVED)
    questions.yaml       # One-at-a-time clarification bank (en, hi, te)
    escalations.yaml     # Deterministic escalation and safe-failure triggers
  corpus/
    manifest.json        # Official government source manifest (with TODO-VERIFY flags)
    README.md            # Corpus curation and verification rules
  core-api/              # Spring Boot 3 / Java 21 (system of record, deterministic rules engine)
  ai-service/            # Python / FastAPI (stateless ASR, extraction, retrieval, explanation, TTS)
  web/                   # React 18 + Vite + TypeScript + Tailwind CSS (mobile-first PWA)
  eval/
    profiles/            # Synthetic evaluation profiles (no real PII)
    speech/              # Speech evaluation manifests & scripts
    runners/             # Evaluation runners
    results/             # Generated evaluation outputs
```

## Core Operating Rules

1. **Do not invent regulation.** Every threshold, pathway rule, and requirement lives in `/rules/*.yaml` with source metadata. Unverified rules are marked `TODO-VERIFY` and evaluate to `UNRESOLVED`.
2. **Deterministic rules decide; the LLM only extracts and explains.** Pathway, category, and requirement statuses are computed exclusively in `core-api`.
3. **Never imply approval.** Every UI screen and exported pack displays the mandatory disclaimer and `MOCK, NOT FILED` watermark.
4. **No real personal data.** Synthetic or organizer-provided profiles only; identifiers are masked (at most last 4 characters) in logs.
5. **Test first for the rules engine.** Scenarios `T1`–`T12` from [docs/build-brief.md](docs/build-brief.md) drive the engine design.

## Quick Start (Local Development)

### 1. Environment variables

```powershell
Copy-Item .env.example .env
```

Leave `AI_PROVIDER_MODE=mock`, `ASR_PROVIDER=mock`, and `TTS_PROVIDER=mock` for offline development. Never commit `.env` or real credentials.

### 2. Database (PostgreSQL 16 + pgvector)

```powershell
docker compose up -d postgres
```

Or run the full stack via Docker Compose:

```powershell
docker compose up --build
```

### 3. Services

| Service | Directory | Default Port | Health Check |
| --- | --- | --- | --- |
| `core-api` (Spring Boot 3 / Java 21) | `core-api/` | `8080` | `GET /api/health` |
| `ai-service` (FastAPI / Python) | `ai-service/` | `8000` | `GET /health` |
| `web` (React + Vite + TypeScript) | `web/` | `5173` | `http://localhost:5173` |
| `postgres` (PostgreSQL 16 + pgvector) | Docker | `5432` | `pg_isready` |

### 4. Local Setup Commands

- **AI Service (`ai-service/`)**:
  ```powershell
  cd ai-service
  .\.venv\Scripts\Activate.ps1
  uvicorn app.main:app --reload --port 8000
  pytest
  ```
- **Web (`web/`)**:
  ```powershell
  cd web
  pnpm dev
  pnpm build
  ```
- **Core API (`core-api/`)**:
  ```powershell
  cd core-api
  .\mvnw.cmd test
  .\mvnw.cmd spring-boot:run
  ```

## Build Phases

- [x] **Phase 0 (Setup):** Repo layout, docs, rules YAML skeletons, corpus manifest, Docker Compose, CI workflow, fail-closed env config.
- [x] **Phase 1 (Rules core):** Deterministic YAML rules engine (`core-api`), `BigDecimal` thresholds, fail-safes, startup validation, `T1`–`T12` unit tests (`TODO-VERIFY` items tracked in `docs/open-items.md`).
- [x] **Phase 2 (Facts & clarification):** Flyway `V2` migration, JPA entities/repos, `AiServiceClient` with graceful fallback, `QuestionBankService`, `SessionService` (confirmation loop, voice-vs-doc conflict detection, re-evaluation diff, immutable audit log, profile import), REST APIs, guided mock extraction, and text-mode React UI.
- [x] **Phase 3 (Grounding):** Flyway `V3` migration (HNSW + GIN indexes on `corpus_chunks`), SHA-256 manifest ingester (`corpus_ingest.py`), swappable `EmbeddingAdapter`, `PgVectorPassageStore` + `InMemoryPassageStore`, `/retrieve`, `/corpus/status`, citation-validated `/explain` with zero-passage refusal, `POST /api/sessions/{id}/explain`, and citation/refusal UI. (Official PDFs `OI-01`–`OI-08` & live providers deferred.)
- [x] **Phase 4 (Voice — pipeline & UI):** Domain vocabulary boost (`voice_vocab.py`), Devanagari/Telugu/Indian-comma/code-mixed number normalizer, `/asr/transcribe` MIME/size validation, `/tts/synthesize` (`slow` rate), `WS /ws/asr` streaming contract, `POST /api/sessions/{id}/voice`, 2-retry `ESC-LOW-ASR` escalation, and accessible browser voice UI (`noiseSuppression`, waveform-free level meter, mute/repeat/slower TTS). (Live ASR/TTS provider credentials deferred — `OI-09`.)
- [x] **Phase 5 (Outputs):** `OutputService`, `GET /api/sessions/{id}/checklist`, `POST /api/sessions/{id}/draft` (`MOCK_DRAFT` vs `ESCALATION_NOTE`), `GET /api/sessions/{id}/pack.json` and watermarked OpenPDF `GET /api/sessions/{id}/pack.pdf` (all 10 sections), plus Checklist / Draft & Pack / Audit UI tabs.
- [x] **Phase 6A (Deterministic Evaluation):** 64 synthetic profiles (`eval/profiles/synthetic_64.json`), `SyntheticProfileEvalTest`, measured 100% pathway/category/req/escalation accuracy and `p95 = 12.22 ms` (`eval/results/deterministic-eval.json`). *(Phase 6B baselines `B1`/`B2`, live speech WER, and token/ASR/TTS cost pending live providers.)*
- [ ] **Phase 7 (Demo):** End-to-end scripted demo covering all five required scenarios.

## Documentation

- [docs/build-brief.md](docs/build-brief.md) — Complete specification
- [docs/architecture.md](docs/architecture.md) — Architecture and API contract
- [docs/system-design.md](docs/system-design.md) — Tech stack, architecture diagrams, and system design at scale
- [docs/open-items.md](docs/open-items.md) — Items marked `TODO-VERIFY`
- [docs/eval-report.md](docs/eval-report.md) — Evaluation methodology and results
- [docs/cost-model.md](docs/cost-model.md) — Unit economics and latency tracking
