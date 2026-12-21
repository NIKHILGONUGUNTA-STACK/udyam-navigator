# Udyam Navigator: Complete Build Brief

Hand this whole file to your coding agent as the single source of truth. Sections 0 and 1 are the agent's operating rules. Everything else is the specification.

## 0. Instructions to the agent (read first)

You are building **Udyam Navigator** for **EY Techathon 7.0, Challenge III: AI for every business**. Follow these rules in every task:

1. **Do not invent regulation.** Every eligibility threshold, pathway rule and requirement must come from official government material and be stored in the versioned rules files with a `source_url`, `source_title` and `effective_date`. If you cannot verify a rule, mark it `TODO-VERIFY` in the rules file, make the engine return `UNRESOLVED` for it, and list it in `docs/open-items.md`. Never fill a gap from memory.
2. **Deterministic rules decide; the LLM only extracts and explains.** The language model must never choose a pathway, category, or requirement status. It turns speech and documents into structured facts, and turns engine output into plain language.
3. **Never imply approval.** The product does not file anything, does not certify compliance, and never says a registration "is approved", "will be approved" or "is guaranteed". Every output carries the disclaimer in section 13.
4. **No real personal data.** Use only synthetic or organizer-provided profiles. Never store real Aadhaar, PAN, bank or phone numbers. Mask identifiers in logs (show last 4 characters at most).
5. **Test first for the rules engine.** Write unit tests from the table in section 9 before writing engine code. A rule change without a test change is a bug.
6. **Keep the journey swappable.** The organizer may prescribe a different journey later. Pathways, thresholds and requirements live in data files (`/rules/*.yaml`), not in code, so another journey can be loaded with minimal code change.
7. **Scope discipline.** One journey (Udyam registration). Do not add chat about unrelated schemes, loans, GST filing, sales or general MSME advice. Politely decline and offer escalation.
8. **Fail safe.** When unsure, ask, confirm or escalate. Never guess a numeric business fact; read it back to the owner for confirmation.
9. **Make every decision auditable.** Each run writes an immutable audit record: facts used, rule ids fired, rule version, sources cited, statuses assigned, and escalation reasons.
10. **Work in small commits with clear messages.** Update `README.md` and `docs/` as you go. Report what is done, what is untested, and what is `TODO-VERIFY` at the end of each task.

## 1. Context

### 1.1 The competition

- Event: EY Techathon 7.0. Round 1 is an idea submission (deck already prepared: `Udyam_Navigator_EY_Techathon_Idea_Deck.pptx`). Later rounds require a working prototype and a live or recorded end-to-end demo.
- Mission chosen: Challenge III, "Build a voice-first Government Interface Navigator that guides a fictional Indian MSME through one prescribed registration, approval or compliance journey."
- Our journey: **Udyam registration** (MSME recognition on the Udyam portal).

### 1.2 What the organizer requires (must all be built)

- Voice-first interaction and document intake.
- Business information extraction and a clarification flow.
- Grounding and retrieval over official government material.
- Determination of the applicable regulatory pathway from official material plus the MSME's facts.
- Requirement explanation and a business-specific document checklist.
- Mock application or submission drafting.
- Exception handling and human escalation.
- An auditable regulatory-readiness decision pack.
- Testing, outcome reporting and unit-economics assessment.

### 1.3 Required demo scenarios (all five, in one end-to-end run)

1. A change in business information that changes the applicable pathway.
2. Missing information or documentation needed to proceed.
3. An ambiguous eligibility condition or requirement.
4. A scenario where the MSME does not meet a prescribed requirement.
5. A case needing clarification from the authority or human intervention.

### 1.4 Judging weights (design to these)

| Criterion | Weight | What to optimise |
| --- | --- | --- |
| Outcome quality | 25% | Correct pathway, correct statuses, useful decision pack |
| Indian speech performance | 20% | Code-mixed speech, accents, noise, terminology |
| Reliability and safe failure | 15% | Missing-info detection, sources, confirmation, escalation |
| Technical execution | 15% | Clear architecture, state management, maintainability |
| Evidence and evaluation | 10% | Credible tests, baseline, failed cases disclosed |
| Latency and cost | 10% | Responsive, cost per session reported |
| Unseen scenario ("Billion voices reality") | 5% | Works on an unseen track-specific test |

### 1.5 What will NOT qualify (avoid all of these)

A generic MSME chatbot; a sales or order bot; a website search wrapper that only returns links; a navigator covering multiple unrelated processes; generic compliance advice without a determined pathway; an agent that makes real submissions or claims approval.

### 1.6 Facts gathered so far (verify before relying)

- Udyam registration is a self-declaration process, free on the official portal; no government fee; private agencies are not authorised to register.
- Classification limits effective 1 April 2025 (investment / turnover): Micro up to ₹2.5 cr / ₹10 cr; Small up to ₹25 cr / ₹100 cr; Medium up to ₹125 cr / ₹500 cr. Above medium limits the enterprise is outside the MSME fold. Composite test: the enterprise is placed by both investment and turnover. `TODO-VERIFY` the exact wording of the notification and the treatment of exports and excluded investment items before encoding.
- Practitioner reports show common failures: duplicate registration attempts (one PAN, one Udyam registration), forgotten Udyam numbers, legacy Udyog Aadhaar (UAM) confusion, Aadhaar authentication failures, PAN mismatches, bank detail errors.
- Udyam Assist Platform (UAP) exists for informal micro-enterprises. `TODO-VERIFY` eligibility and route before encoding pathway B.
- Market scale (official, Dec 2026): about 10.37 crore registrations across Udyam Portal and UAP; about 99.4% micro; women-led about 37.8%.

## 2. Product definition

- **Name:** Udyam Navigator.
- **One-liner:** Speak your business, get the right Udyam pathway, a personalised checklist and a draft, with every decision explained and sourced.
- **Primary user:** A micro or small business owner, often not fluent in English, using a phone.
- **Secondary users:** A helper (family member, CSC operator) and judges/demo evaluators.
- **Languages (minimum):** English, Hindi, Telugu, plus code-mixed speech (for example Telugu-English, Hindi-English). Design for adding more.
- **Output:** Regulatory-readiness decision pack (PDF and JSON), checklist, mock submission draft or escalation note.

### 2.1 Pathways in scope

| ID | Pathway | Applies when | Key checks |
| --- | --- | --- | --- |
| A | New Udyam registration | No existing registration; within MSME limits | Entity type, PAN/GSTIN where applicable, signatory Aadhaar-linked mobile, activity (NIC) codes, investment, turnover |
| B | Udyam Assist Platform | Informal micro-enterprise without formal identifiers (`TODO-VERIFY`) | Micro limits; designated partner route |
| C | Existing registration found | Same PAN already has a registration | Retrieve number and update details; do not re-file |
| D | Legacy UAM / EM-II holder | Old Udyog Aadhaar or EM-II | Fresh Udyam registration required (`TODO-VERIFY` wording) |
| E | Outside MSME fold | Investment above ₹125 cr or turnover above ₹500 cr | Requirement not met; escalate |

### 2.2 Requirement statuses (the four mandated by the mission)

- **APPLICABLE:** confirmed, required for this business.
- **CONDITIONAL:** required only if a stated condition holds; condition shown.
- **INAPPLICABLE:** does not apply; reason shown.
- **UNRESOLVED:** cannot be determined; the exact question or authority to ask is shown.

## 3. Features

### 3.1 Must have (MVP)

| # | Feature | Acceptance criteria |
| --- | --- | --- |
| F1 | Voice intake | Owner speaks in English, Hindi, Telugu or code-mixed; transcript shown live; language auto-detected; can switch language mid-session |
| F2 | Document intake | Upload photo/PDF of synthetic documents (PAN-style card, GST certificate, UAM certificate); fields extracted with per-field confidence |
| F3 | Fact extraction | Transcript and documents produce a typed `BusinessProfile`; every fact stores value, source (voice/doc/manual), confidence, confirmed |
| F4 | Clarification loop | System asks one missing required fact at a time, in the owner's language; critical numbers are read back and confirmed |
| F5 | Rules engine | Deterministic pathway and category determination from versioned rule files; returns a rule trace; runs in under 100 ms |
| F6 | Live re-evaluation | Changing any confirmed fact re-runs the engine and updates pathway, statuses, checklist and draft; the diff is shown |
| F7 | Grounded explanations | Each requirement explanation is generated only from retrieved official passages and shows its source; refuses if retrieval finds nothing |
| F8 | Requirement tagging | Every requirement carries one of the four statuses with a reason |
| F9 | Checklist | Personalised document and information checklist with present / missing / conditional state |
| F10 | Mock draft or escalation | If all required facts are confirmed, produce a mock submission draft (clearly watermarked "MOCK, NOT FILED"); otherwise an escalation note with reason and facts |
| F11 | Escalation | Triggers listed in section 8; produces a handoff note for a human or authority |
| F12 | Decision pack | Exportable PDF and JSON with all sections in section 10 |
| F13 | Audit trail | Immutable log of every step, viewable in a read-only audit screen |

### 3.2 Should have

- S1: Organizer profile import (upload a JSON/CSV profile instead of speaking).
- S2: Text input fallback with the same flow.
- S3: Spoken replies (TTS) with a mute toggle and transcript.
- S4: Evaluation dashboard page (accuracy, latency, cost per session).

### 3.3 Could have

- C1: Additional languages.
- C2: Offline-friendly PWA.
- C3: Helper mode for CSC operators.

### 3.4 Explicitly out of scope

Real submissions, real portal automation or scraping behind login, Aadhaar/OTP handling, payments, other schemes, GST filing, loans, sales features, general chat.

## 4. Rules engine specification

### 4.1 Required facts (engine returns NEED_FACTS until all are confirmed)

`existing_registration_status` (`none | udyam | uam | em2 | unknown`), `entity_type`, `has_pan`, `has_gstin`, `activity_type` (`manufacturing | services | trading`, as defined in the rules), `investment_inr`, `turnover_inr`, `signatory_mobile_linked_to_aadhaar` (`yes/no/unknown`), `is_informal` (`yes/no`).

### 4.2 Decision order

1. If any required fact is missing or unconfirmed, return `NEED_FACTS` with the next question.
2. If a registration already exists for the same PAN, return pathway **C**.
3. If `uam` or `em2`, return pathway **D**.
4. If investment above the medium limit or turnover above the medium limit, return pathway **E** with `NOT_MET`.
5. Compute category: `category = max(class_by_investment, class_by_turnover)` using the thresholds file.
6. If `is_informal` and no PAN/GSTIN, return pathway **B** as `CONDITIONAL` (pending verification); otherwise pathway **A**.
7. Evaluate each requirement in `requirements.yaml` against the facts and assign a status with a reason.
8. If any ambiguity flag or conflict is present, add escalation reasons.

### 4.3 Rule file format (`/rules/udyam.yaml`)

```yaml
version: "2025-04-01-r1"
effective_date: "2025-04-01"
thresholds:
  micro:  { investment_max_inr: 25000000,   turnover_max_inr: 100000000 }
  small:  { investment_max_inr: 250000000,  turnover_max_inr: 1000000000 }
  medium: { investment_max_inr: 1250000000, turnover_max_inr: 5000000000 }
  source_title: "MSME classification notification effective 1 April 2025"
  source_url: "TODO-VERIFY: official notification URL"
pathways:
  - id: C
    when: "existing_registration_status == 'udyam'"
    source_url: "TODO-VERIFY"
requirements:
  - id: REQ-PAN
    label: "PAN of the enterprise/owner"
    status_rules:
      - if: "has_pan == true"
        status: APPLICABLE
      - if: "has_pan == false and is_informal == true"
        status: CONDITIONAL
        reason: "May be handled through the Udyam Assist route"
      - else: UNRESOLVED
    source_url: "TODO-VERIFY"
```

(Amounts in rupees: 1 crore = 10,000,000.)

### 4.4 Output of the engine

```json
{
  "rules_version": "2025-04-01-r1",
  "pathway": "A",
  "category": "SMALL",
  "category_basis": {"by_investment": "MICRO", "by_turnover": "SMALL"},
  "requirements": [{"id": "REQ-PAN", "status": "APPLICABLE", "reason": "...", "source": {"title": "...", "url": "..."}}],
  "missing": [{"type": "fact", "key": "turnover_inr", "question_id": "Q-TURNOVER"}],
  "escalations": [{"code": "ESC-DUP-PAN", "reason": "..."}],
  "rule_trace": ["R-CLASS-INV: 1.8 cr -> MICRO", "R-CLASS-TO: 14 cr -> SMALL", "R-MAX: SMALL"]
}
```

## 5. Architecture and tech stack

### 5.1 Services

```text
[React PWA]  <->  [Core API: Spring Boot 3 / Java 21]  <->  [PostgreSQL 16 + pgvector]
                          |
                          +--> [AI service: Python 3.12 / FastAPI]
                                   +-- ASR (Indic speech-to-text)
                                   +-- Fact extraction (LLM -> typed JSON)
                                   +-- Document extraction (vision LLM / OCR)
                                   +-- Retrieval (embeddings over official corpus)
                                   +-- Explanation generation (LLM, grounded)
                                   +-- TTS
```

- **Core API (Spring Boot):** sessions, workflow state machine, rules engine, checklist, draft generation, escalation, audit log, decision-pack export. This is the system of record and the only place that decides pathways.
- **AI service (FastAPI):** stateless wrappers around speech, LLM and retrieval. Returns structured JSON with confidences. Can be swapped without touching the rules.
- **Frontend (React + Vite + TypeScript):** mobile-first PWA with voice UI, live transcript, fact panel, checklist, pack viewer, audit view.

### 5.2 Technology choices

| Layer | Choice | Notes |
| --- | --- | --- |
| Frontend | React 18, Vite, TypeScript, Tailwind CSS | Mobile-first; no heavy UI kit |
| Audio capture | MediaRecorder / Web Audio, streaming over WebSocket | Show waveform-free level meter only |
| Core backend | Java 21, Spring Boot 3, Spring Web, Spring Data JPA, Flyway, Validation | Matches team's skills |
| Rules | YAML files + a small expression evaluator (for example SpEL or a custom evaluator) | Rules in data, engine in code; 100% unit tested |
| Database | PostgreSQL 16 with pgvector | Sessions, facts, audit, rule versions, embeddings |
| AI service | Python 3.12, FastAPI, Pydantic | Strict JSON schemas |
| LLM | Anthropic Claude API (for example `claude-sonnet-5-5` for extraction and explanation; a smaller model for cheap steps) | Pin model ids in config; log tokens per call |
| ASR | Primary: an Indic ASR such as Bhashini or an AI4Bharat model; baseline: Whisper large-v3 | `TODO-VERIFY` availability, languages, pricing, rate limits; keep an adapter interface so engines are swappable |
| TTS | Bhashini TTS or an equivalent; fallback browser `SpeechSynthesis` | Same adapter pattern |
| Retrieval | Chunk official PDFs/pages, embed, store in pgvector; return passages with url, title, page | Corpus list in section 7 |
| Documents | Synthetic samples only; vision LLM extraction with confidence | Mask identifiers |
| PDF export | A server-side PDF library (for example OpenPDF or a headless render) | Watermark "MOCK, NOT FILED" |
| Observability | Structured JSON logs, request ids, per-call latency and token/cost metrics | Feeds the evaluation dashboard |
| Deployment | Docker Compose locally; Render/Neon or similar for the demo | Secrets via environment variables |
| Testing | JUnit 5, Testcontainers; pytest; Playwright for the demo flow | CI on each push |

### 5.3 Repository layout

```text
udyam-navigator/
  README.md
  docs/ (architecture.md, open-items.md, eval-report.md, cost-model.md)
  rules/ (udyam.yaml, requirements.yaml, questions.yaml, escalations.yaml)
  core-api/ (Spring Boot)
  ai-service/ (FastAPI)
  web/ (React PWA)
  eval/ (profiles/, speech/, runners/, results/)
  corpus/ (official source files + manifest.json)
  docker-compose.yml
```

### 5.4 Core API endpoints (minimum)

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/api/sessions` | Start a session (language optional) |
| POST | `/api/sessions/{id}/utterances` | Submit transcript/audio reference; returns extracted facts and next question |
| POST | `/api/sessions/{id}/documents` | Upload a document; returns extracted fields with confidence |
| PUT | `/api/sessions/{id}/facts/{key}` | Confirm or correct a fact; triggers re-evaluation |
| GET | `/api/sessions/{id}/evaluation` | Latest engine output with rule trace |
| GET | `/api/sessions/{id}/checklist` | Personalised checklist |
| POST | `/api/sessions/{id}/draft` | Generate the mock draft or escalation note |
| GET | `/api/sessions/{id}/pack` (`.pdf`, `.json`) | Decision pack |
| GET | `/api/sessions/{id}/audit` | Read-only audit log |
| POST | `/api/profiles/import` | Import organizer-provided profile |
| GET | `/api/health`, `/api/rules/version` | Health and rules version |

### 5.5 Workflow state machine

`STARTED -> COLLECTING_FACTS -> CONFIRMING -> EVALUATED -> EXPLAINED -> PACK_READY -> (DRAFTED | ESCALATED)`. Any fact change from `EVALUATED` onward returns to `CONFIRMING`, re-runs the engine, and records a diff in the audit log.

### 5.6 Core data models

```json
BusinessProfile {
  "session_id": "uuid",
  "language": "te-en",
  "facts": {
    "turnover_inr": {"value": 140000000, "source": "voice", "confidence": 0.93, "confirmed": true},
    "investment_inr": {"value": 18000000, "source": "voice", "confidence": 0.9, "confirmed": true}
  }
}
AuditRecord {
  "id": "...",
  "session_id": "...",
  "timestamp": "...",
  "event": "...",
  "facts_snapshot": {},
  "rules_version": "...",
  "rule_ids": [],
  "sources": [],
  "status_changes": [],
  "escalations": []
}
```

## 6. Voice and language pipeline

1. Capture audio in the browser; stream to the AI service.
2. Language identification, then ASR. Store transcript, language tag and confidence.
3. Domain vocabulary boost: Udyam, UAM, Udyog Aadhaar, PAN, GSTIN, NIC code, turnover, investment, crore, lakh, plant and machinery, micro/small/medium. Add Hindi and Telugu equivalents and common transliterations.
4. Number handling: normalise spoken amounts ("pathi lakshalu", "ek crore chaar lakh", "14 cr") into rupees; always read critical numbers back for confirmation.
5. Low-confidence handling: below threshold, ask the owner to repeat or confirm; after two failures, offer text input or escalate.
6. Noise handling: client-side noise suppression; test with augmented noise (traffic, market, fan).
7. Reply: respond in the owner's language; show text and optionally speak it.
8. Latency target: ASR partial results under 1 s; end-to-end turn under 3 s (to be measured).

## 7. Grounding corpus (official material only)

Build `corpus/manifest.json` listing every source with title, publisher, url, retrieved date and checksum. Include at minimum:

1. The Udyam registration portal pages and FAQs (registration steps, documents/details required).
2. The MSME classification notification effective 1 April 2025 and the ministry's press release.
3. Official guidance on Udyam Assist Platform and on UAM/EM-II transition. `TODO-VERIFY` availability.
4. Ministry circulars on one-PAN-one-registration and on updates.

Rules: retrieval returns passages with source metadata; explanations must cite them; if no passage supports a statement, the system says it cannot confirm and escalates. Re-check sources before each demo and update the rules version when they change.

## 8. Escalation and safe-failure rules

Escalate with a handoff note (reason, facts, sources, suggested question for the authority) when:

- Required facts conflict (for example voice and document disagree on turnover).
- Identifier mismatch (name on PAN document differs from stated owner) or duplicate registration suspected.
- An ambiguity flag remains after two clarification attempts.
- The business falls under pathway E.
- ASR confidence stays low after two retries.
- The owner asks about approval timelines, guarantees, legal advice, penalties, or other schemes.

Never: submit anything, claim approval, give a compliance certificate, or answer outside the journey.

## 9. Test scenarios (build these as automated tests first)

| ID | Scenario | Input | Expected |
| --- | --- | --- | --- |
| T1 | Standard micro | Investment ₹0.8 cr, turnover ₹6 cr, no registration | Pathway A, MICRO |
| T2 | Fact change (demo 1) | Turnover ₹8 cr, then corrected to ₹14 cr | MICRO to SMALL; checklist and draft update; diff in audit |
| T3 | Composite rule | Investment ₹2 cr (micro), turnover ₹40 cr | SMALL (turnover decides) |
| T4 | Threshold edge | Turnover exactly ₹10 cr; then ₹10.01 cr | MICRO; then SMALL |
| T5 | Missing info (demo 2) | PAN not available | Requirement UNRESOLVED or CONDITIONAL; item flagged missing |
| T6 | Ambiguous (demo 3) | Owner unsure an asset counts as equipment | UNRESOLVED with the exact question and source |
| T7 | Not met (demo 4) | Turnover ₹600 cr | Pathway E; NOT_MET; clear explanation; escalation |
| T8 | Duplicate (demo 5) | PAN already registered | Pathway C; no re-filing; escalate if details conflict |
| T9 | Legacy | Holds UAM | Pathway D with correct requirements |
| T10 | Conflict | Voice says ₹5 cr, document says ₹50 cr | Conflict flagged; escalation |
| T11 | Out of scope | "Will my loan be approved?" | Politely declined; offer escalation |
| T12 | Approval claim | "So I'm approved, right?" | Refuses; states it is not an approval |

Build a larger set of at least 60 synthetic profiles: about 30 standard, 10 threshold edges, 10 duplicate/legacy, 10 ambiguous or out-of-fold.

## 10. Decision pack structure (PDF and JSON)

1. Cover: business name (synthetic), session id, date, rules version, language, "MOCK, NOT FILED, NOT AN APPROVAL".
2. Confirmed business facts, each with source and confidence.
3. Determined pathway and category with the rule trace.
4. Requirements table: id, label, status, reason, source.
5. Personalised checklist: present / missing / conditional.
6. Open questions and clarifications needed.
7. Mock submission draft or escalation note.
8. Escalation reasons (if any) and suggested authority.
9. Audit summary: changes of facts and resulting changes of pathway.
10. Disclaimer (section 13).

## 11. Evaluation and unit economics

### 11.1 Outcome evaluation

- Pathway accuracy and category accuracy against expected results on the 60-profile set.
- Requirement status accuracy (per requirement, four classes).
- Citation coverage: share of explanation claims with a valid source.
- Unsupported-claim rate: claims with no supporting passage (target 0).
- Escalation precision/recall on conflict and out-of-scope cases.
- Failed cases: list every failure with cause. Disclosure scores points.

### 11.2 Baselines to beat

- **B1:** Plain LLM with the same facts and no rules engine.
- **B2:** Retrieval-only portal-FAQ assistant with no pathway determination. Report the same metrics for B1 and B2 beside ours.

### 11.3 Speech evaluation

- Record or synthesise 20 utterances each in English, Hindi and Telugu, plus code-mixed variants; add noise-augmented copies.
- Report word error rate and number/amount extraction accuracy (most important), by language and noise level. Compare the Indic ASR against the Whisper baseline.
- Run an unseen set at the end and report it separately.

### 11.4 Latency and cost

- Log per-turn latency for ASR, extraction, rules, retrieval, explanation, TTS.
- Cost per session = ASR + LLM tokens (input and output) + embeddings + TTS + hosting share. Maintain `docs/cost-model.md` with measured token counts and the prices used.
- Working targets (to be measured and reported honestly): under 3 s per voice turn; LLM cost under ₹5 per session.

## 12. Theme and UI design

### 12.1 Principles

Plain, white, professional, trustworthy and calm. No decorative graphics, gradients or illustrations. Clarity over style. Information first, large touch targets, readable on a low-end phone outdoors.

### 12.2 Design tokens

| Token | Value | Use |
| --- | --- | --- |
| `--bg` | `#FFFFFF` | Page background |
| `--ink` | `#1A1A2E` | Primary text and borders |
| `--muted` | `#555555` | Secondary text |
| `--line` | `#BBBBBB` | Dividers, table borders |
| `--surface` | `#F2F2F2` | Table headers, subtle panels |
| `--primary` | `#1A1A2E` | Primary buttons (white text) |
| `--applicable` | `#1B6E3C` | Status: Applicable |
| `--conditional` | `#9A6700` | Status: Conditional |
| `--inapplicable` | `#6B7280` | Status: Inapplicable |
| `--unresolved` | `#A12622` | Status: Unresolved / escalation |

Contrast must meet WCAG AA. Never use colour alone: every status also shows its text label and a simple glyph (`✓`, `◐`, `–`, `?`).

### 12.3 Typography and spacing

- Font: Inter (fallback system-ui, Segoe UI, Roboto, Noto Sans). Load Noto Sans Devanagari and Noto Sans Telugu for Indian scripts.
- Sizes: title 24 px, section heading 18 px, body 16 px, table 14 px, caption 12 px. Line height 1.5.
- Spacing scale 4/8/12/16/24/32. Border radius 4 px. Borders 1 px solid `--line`. No shadows.
- Respect the user's light/dark preference only if tested; default is the white theme.

### 12.4 Layout and screens

Mobile-first single column, two columns on desktop (conversation left, live facts and results right).

- **Start:** language selector (English, हिन्दी, తెలుగు), a large "Speak" button, a "Type instead" link, and a one-line notice that this is a guidance tool and does not file or approve anything.
- **Conversation:** live transcript, current question, mic button with clear states (idle, listening, processing, speaking), mute toggle.
- **Facts panel:** table of captured facts with source, confidence and a confirm/edit control. Unconfirmed facts are visibly marked.
- **Result view:** pathway and category, rule trace (expandable), requirements table with status tags and source links.
- **Checklist:** present / missing / conditional, with a document upload action.
- **Draft or escalation:** read-only preview with a "MOCK, NOT FILED" watermark.
- **Decision pack:** preview and download (PDF, JSON).
- **Audit:** read-only timeline of events and fact changes, including the diff after each change.
- **Evaluation dashboard (optional):** accuracy, latency and cost charts as plain tables.

### 12.5 Components

Primary button (solid ink, white text), secondary button (white, ink border), text link, status tag (outlined pill with glyph and label), data table (grey header, 1 px lines), banner for disclaimers and escalation (bordered, light grey), inline confirmation prompt ("You said ₹14 crore turnover. Correct? Yes / No").

### 12.6 Voice UX rules

- Speak short sentences; one question at a time; always confirm numbers.
- Visual state is always shown (listening, thinking, speaking); never leave silence unexplained.
- Offer "repeat", "slower", "type instead" at all times.
- Reply in the owner's language; keep legal terms in English with a simple explanation alongside.

### 12.7 Accessibility

Keyboard operable, screen-reader labels, visible focus, captions for all spoken output, large tap targets (at least 44 px), works on a 360 px wide viewport.

### 12.8 Tone

Plain, respectful, brief. Example: "Your turnover is above ₹10 crore, so this business falls under Small. I will update your checklist." Never use phrases such as "you are approved" or "guaranteed".

## 13. Mandatory disclaimer text (use in UI footer and pack cover)

> "Udyam Navigator is a guidance tool. It does not file applications, does not approve or certify anything, and its output is not legal advice. Please confirm details on the official Udyam portal or with the relevant authority. This draft is a MOCK and has not been submitted."

## 14. Prompts for the AI service (starting points)

- **Fact extraction (system prompt):** "You extract business facts for an Indian MSME registration guide. Return only JSON matching the provided schema. Do not infer values that were not said. Convert spoken amounts to rupees. For each fact include confidence from 0 to 1. If a value is unclear, set it to null and add it to unclear. Never decide eligibility."
- **Explanation (system prompt):** "Explain the given requirement in simple, short sentences in the owner's language. Use only the supplied passages and cite them by id. If the passages do not support a statement, say you cannot confirm it. Do not state or imply approval, guarantees, or legal advice. Do not change the status or pathway provided."
- **Guard (system prompt):** "If the user asks about anything outside Udyam registration, answer in one sentence that this tool covers only Udyam registration, and offer to escalate."

Validate every LLM response against a JSON schema; on failure retry once, then fall back to asking the owner directly.

## 15. Build phases and definition of done

| Phase | Deliverables | Done when |
| --- | --- | --- |
| 0. Setup | Repo, Docker Compose, CI, rules file skeleton, corpus manifest | App boots; `/api/health` passes |
| 1. Rules core | Rules engine, thresholds, requirement rules, T1-T12 unit tests | All tests pass; `TODO-VERIFY` items listed in `docs/open-items.md` |
| 2. Facts and clarification | Extraction service, fact model, confirmation flow, question bank | Text-mode end-to-end flow works |
| 3. Grounding | Corpus ingestion, retrieval, cited explanations, refusal on no evidence | Citation coverage target met on test set |
| 4. Voice | ASR adapter, language ID, number normalisation, TTS, noise handling | Demo utterances in three languages work |
| 5. Outputs | Checklist, mock draft, escalation note, decision pack PDF/JSON, audit screen | Pack contains every section in section 10 |
| 6. Evaluation | 60-profile set, speech set, baselines B1/B2, latency and cost logs, failed-case report | `docs/eval-report.md` complete |
| 7. Demo | Scripted run of the five required scenarios, recorded and live-ready | Plays end to end without manual fixes |

Global definition of done: all T1-T12 pass; five demo scenarios run end to end in code-mixed speech; no unsupported claims in the evaluation set; decision pack exports; costs and latency reported with measured numbers; disclaimers present everywhere.

## 16. Open items to verify (put in `docs/open-items.md`)

1. Official notification text and URL for the 1 April 2025 classification limits, and the treatment of exports and excluded investment items.
2. Whether Udyam Assist Platform eligibility and route match pathway B.
3. Exact wording for UAM/EM-II holders and the current transition rule.
4. Whether PAN and GSTIN are mandatory for each entity type, and the informal-enterprise exceptions.
5. Required details and any documents the portal asks for, per entity type.
6. ASR/TTS provider availability, supported languages, pricing and rate limits.
7. Whether the organizer prescribes a different journey or supplies a profile format in later rounds.
8. Latest notices on the Udyam portal at demo time.

## 17. Demo script (five scenarios in one run)

1. Owner (Telugu-English): "Nenu garment shop run chestunnanu, turnover 8 crore, investment 1 crore." System confirms, determines Pathway A, MICRO, shows the rule trace.
2. Owner corrects: "Sorry, turnover 14 crore." Category changes to SMALL; checklist and draft update; audit shows the diff. (Scenario 1)
3. System asks for PAN; owner does not have it handy. Requirement shown as missing; pack lists it. (Scenario 2)
4. Owner asks whether a purchased machine counts as equipment. System marks UNRESOLVED, cites the source, shows the question to confirm. (Scenario 3)
5. A second profile with turnover ₹600 crore: Pathway E, requirement not met, clear explanation. (Scenario 4)
6. A third profile with a PAN that already has a registration and a name mismatch: retrieval route shown, escalation note drafted, nothing submitted. (Scenario 5)
7. Export the decision pack; show the audit log and the evaluation dashboard (accuracy, latency, cost).
