# System Design, Tech Stack & Architecture at Scale

## 1. Tech Stack, Technologies & Tools

| Layer | Technology / Tool | Role | Why Chosen (Judging Alignment) |
| --- | --- | --- | --- |
| **Frontend (PWA)** | React 18, Vite 6, TypeScript 5 (strict), Tailwind CSS 3, `pnpm` | Mobile-first voice-first UI (`en`, `hi`, `te`, code-mixed) with WCAG AA tokens | Fast load on low-end phones; zero heavy UI kit; strict typing; accessible glyphs (`✓`, `◐`, `–`, `?`) |
| **Audio & Voice** | Web Audio / MediaRecorder + WebSocket streaming; swappable `ASRAdapter` / `TTSAdapter` | Live speech intake, Indic number normalization, low-confidence retry, TTS with caption fallback | Directly serves **Indian speech performance (20%)**; swap Bhashini / AI4Bharat / Whisper without touching core logic |
| **Core Backend** | Java 21 bytecode (`--release 21`), Spring Boot 3.4.5, Spring Web, Data JPA, Validation, Flyway, SnakeYAML (`SafeConstructor`), OpenPDF | System of record, workflow state machine, deterministic rules engine, checklist, mock draft, PDF/JSON pack, immutable audit log | Strict typing, mature transactional safety, `<1 ms` rules eval, strong **Technical execution (15%)** and **Outcome quality (25%)** |
| **AI Service** | Python 3.12 (Docker) / FastAPI, Pydantic v2, `httpx`, Anthropic SDK, `ruff`, `pytest` | Stateless wrappers for ASR, fact extraction, document OCR, retrieval, grounded explanation, scope guard, TTS | Best ecosystem for Indic speech/ML/LLM; strict JSON schema validation; zero regulatory authority |
| **Database & Vector Store** | PostgreSQL 16 + `pgvector` (`pgvector/pgvector:pg16`), Flyway SQL migrations | Sessions, confirmed facts, append-only audit trail, corpus chunks + embeddings (`vector(1024)`) | Single ACID store for relational facts + vector grounding; eliminates split-brain sync bugs at MVP scale |
| **Rules & Journey Config** | Versioned YAML (`/rules/*.yaml`) + custom safe recursive-descent expression evaluator (`BigDecimal`) | Thresholds, pathways A–E, requirements, multilingual question bank, escalations | Zero hardcoded regulation; zero SpEL/code-injection surface; swappable journey in minutes |
| **Testing & Quality** | JUnit 5, Spring Boot MockMvc, H2 (test), Testcontainers (CI/Postgres), `pytest`, `ruff`, `tsc`, Playwright (Phase 7) | Test-first `T1`–`T12` + boundary/fail-safe tests, API/CORS tests, lint, type checks | Directly supports **Evidence & evaluation (10%)** and **Reliability & safe failure (15%)** |
| **Infra & CI/CD** | Docker Compose, multi-stage Dockerfiles (`maven:3.9-eclipse-temurin-21-alpine`, `python:3.12-slim`, `node:20-alpine`), GitHub Actions CI | Reproducible builds, fail-closed env config, automated tests on every push | Production parity from local dev through cloud deployment (e.g. Render / Neon / Cloud Run / EKS) |

## 2. Service Architecture

```mermaid
flowchart LR
    U["MSME Owner / CSC Helper (Mobile PWA)"] -->|"HTTPS / WSS"| EDGE["API Gateway / Reverse Proxy (TLS, Rate Limit, WAF)"]
    EDGE --> WEB["web (React 18 Static / CDN)"]
    EDGE --> API["core-api (Spring Boot 3 / Java 21)"]
    API -->|"ACID SQL (Pooled)"| PG["PostgreSQL 16 + pgvector"]
    API -->|"Internal mTLS / HTTP JSON"| AI["ai-service (FastAPI / Python 3.12)"]
    API -.->|"Startup Load (Read-Only)"| RULES["/rules/*.yaml (Versioned Bundle)"]
    AI -->|"Adapters"| ASR["ASR / TTS (Bhashini / AI4Bharat / Whisper)"]
    AI -->|"Pinned Model IDs"| LLM["LLM API (Extraction / Explanation / Guard)"]
    AI -->|"Read-Only Retrieval"| PG
```

### Key Architectural Invariants

1. **Deterministic core owns decisions.** `ai-service` never selects a pathway, category, or requirement status. `core-api` evaluates `/rules/*.yaml` using `BigDecimal` math and returns `rule_trace`, `rule_ids`, `unverified_sources`, and the mandatory disclaimer.
2. **Fail safe on missing/invalid/unknown data.** Missing or unconfirmed facts return `NEED_FACTS`; invalid/negative/`NaN`/bad enum facts are rejected as `invalid_fact`; `existing_registration_status == 'unknown'` halts as `UNRESOLVED` with `ESC-UNKNOWN-REG` instead of silently routing to Pathway A.
3. **Immutable audit trail.** Every workflow transition and fact change appends an `audit_records` row (`facts_snapshot`, `rules_version`, `rule_ids`, `sources`, `status_changes`, `escalations`).
4. **PII boundary & masking.** Synthetic data only in dev/demo; no Aadhaar numbers or OTPs ever collected; identifiers masked to at most the last 4 characters before logging or auditing.
5. **Strict grounding & scope guard.** `/explain` refuses and flags escalation whenever zero official passages are retrieved; `/guard` blocks approval claims and out-of-scope questions.

### Workflow State Machine

```mermaid
stateDiagram-v2
    [*] --> STARTED
    STARTED --> COLLECTING_FACTS
    COLLECTING_FACTS --> CONFIRMING
    CONFIRMING --> EVALUATED
    EVALUATED --> EXPLAINED
    EXPLAINED --> PACK_READY
    PACK_READY --> DRAFTED
    PACK_READY --> ESCALATED
    EVALUATED --> CONFIRMING : fact changed (re-eval + audit diff)
    EXPLAINED --> CONFIRMING : fact changed (re-eval + audit diff)
    PACK_READY --> CONFIRMING : fact changed (re-eval + audit diff)
```

## 3. System Design at Scale (Demo -> Millions of Indian MSMEs)

| Concern | Hackathon / MVP | Production Scale (India-wide MSMEs) |
| --- | --- | --- |
| **Traffic & Compute** | 1 replica each in Docker Compose | Stateless `core-api` & `ai-service` behind autoscaling (HPA on CPU/p95 latency/queue depth); static `web` PWA served from an India-region CDN |
| **Database & Pooling** | Single PostgreSQL 16 + `pgvector` | Managed Postgres HA (primary + Multi-AZ replica in India region, e.g., `ap-south-1`), PgBouncer transaction pooling, read replicas for evaluation/audit/reporting queries |
| **Vector Retrieval** | Exact / small `pgvector` corpus (<1K chunks) | HNSW index on `corpus_chunks(embedding)` filtered by `rules_version` + `effective_date`, with hybrid BM25 + dense retrieval and semantic cache for repeated requirement explanations |
| **Audio & Voice Pipeline** | Direct REST / WebSocket turn | Dedicated streaming gateway -> bounded queues with backpressure -> separate GPU/serverless ASR worker pools (autoscaled by audio concurrency), chunked VAD, client-side noise suppression, 2-retry fallback to text |
| **LLM Cost & Latency (FinOps)** | Mock mode / direct API | Model tiering (cheap model for guard/intent, stronger model only for complex extraction/explanation), prompt caching, token/cost budget alarms per session (target `< ₹5 / session`), single retry + deterministic fallback |
| **Reliability & Resilience** | Sync HTTP calls | Timeouts + circuit breakers + exponential backoff with jitter between `core-api` and `ai-service`; idempotency keys on `POST /sessions`, `PUT /facts/{key}`, `POST /draft`; graceful degradation to manual/text mode if ASR/LLM is down |
| **Audit & Compliance** | Append-only `audit_records` table | Monthly time-partitioned `audit_records` table with DB role revoking `UPDATE`/`DELETE`, cold archival to encrypted object storage (WORM / Object Lock), SHA-256 hash chaining for tamper evidence |
| **Security & Secrets** | `.env` fail-closed (no hardcoded secrets) | KMS / Secrets Manager injection, Workload Identity / IRSA, mTLS service-to-service, WAF + per-IP/session rate limiting, strict CORS, upload malware scanning + MIME/size limits, India data residency (DPDP Act alignment) |
| **Document Storage** | In-memory stub | Pre-signed short-lived uploads to encrypted private object storage with automatic TTL deletion after session completion |
| **Rules Deployment** | Mounted read-only `/rules/*.yaml` | GitOps versioned rule bundles signed with checksums; canary validation against the 60+ synthetic regression suite before promoting a new `rules_version`; zero-downtime hot reload |
| **Observability** | Structured logs + timing fields | OpenTelemetry traces across `web -> core-api -> ai-service -> pg/LLM/ASR`, Prometheus/Grafana SLO dashboards (turn p95 `< 3 s`, rules p99 `< 20 ms`, unsupported-claim rate `0%`, error budget alerts) |
