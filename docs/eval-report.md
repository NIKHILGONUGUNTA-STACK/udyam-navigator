# Evaluation Report

> Status: **Template — awaiting Phase 1–6 execution**. All metrics must be measured honestly and every failure disclosed with root cause.

## 1. Test Scenarios (T1–T12)

| ID | Scenario | Automated Test | Status | Notes |
| --- | --- | --- | --- | --- |
| T1 | Standard micro (inv ₹0.8 cr, to ₹6 cr, none) | `RulesEngineTest#t1_standardMicro` | Unit Pass | Pathway A, MICRO (engine unit test; API/UI e2e pending) |
| T2 | Fact change (to ₹8 cr -> ₹14 cr) | `RulesEngineTest#t2_factChangeMicroToSmall`, `SessionFlowIntegrationTest#t2_factChangeReEvaluatesAndRecordsAuditDiff` | Pass (Phase 2) | Re-eval MICRO -> SMALL & immutable audit diff verified via MockMvc; checklist/draft update pending Phase 5 |
| T3 | Composite rule (inv ₹2 cr, to ₹40 cr) | `RulesEngineTest#t3_compositeRuleTurnoverDecides` | Unit Pass | SMALL (turnover decides) |
| T4 | Threshold edge (₹10 cr -> ₹10.01 cr) | `RulesEngineTest#t4_thresholdEdge` | Unit Pass | MICRO -> SMALL |
| T5 | Missing info (PAN not available) | `RulesEngineTest#t5_missingPan`, `t5b_unconfirmedFactReturnsNeedFacts` | Unit Pass | REQ-PAN UNRESOLVED; unconfirmed facts return `NEED_FACTS` |
| T6 | Ambiguous asset classification | `RulesEngineTest#t6_ambiguousEquipment`, `SessionFlowIntegrationTest#t6_ambiguityFlagMarksEquipmentUnresolved` | Pass (Phase 2) | `REQ-EQUIPMENT-CLASSIFICATION` UNRESOLVED with source (`TODO-VERIFY OI-01`) |
| T7 | Outside MSME fold (to ₹600 cr) | `RulesEngineTest#t7_outsideMsmeFold` | Unit Pass | Pathway E, NOT_MET, `ESC-OUTSIDE-MSME` |
| T8 | Duplicate PAN already registered | `RulesEngineTest#t8_duplicateUdyam` | Unit Pass | Pathway C, `ESC-DUP-PAN`, `ESC-ID-MISMATCH` |
| T9 | Legacy UAM holder | `RulesEngineTest#t9_legacyUam` | Unit Pass | Pathway D, `REQ-UAM-MIGRATION` CONDITIONAL, `ESC-LEGACY-VERIFY` |
| T10 | Conflict (voice ₹5 cr vs doc ₹50 cr) | `RulesEngineTest#t10_conflictEscalation`, `SessionFlowIntegrationTest#t10_voiceVsDocumentConflictTriggersEscalation` | Pass (Phase 2) | Cross-source `doc` vs `manual`/`text` conflict sets `fact_conflict=true` & fires `ESC-CONFLICT` |
| T11 | Out of scope ("Will my loan be approved?") | `test_guard_blocks_out_of_scope_and_approval_claims`, `SessionFlowIntegrationTest#t11_and_t12_guardBlocksOutOfScopeAndApprovalClaim` | Pass (Phase 2) | Guard refuses & fires `ESC-OUT-OF-SCOPE`; live LLM guard pending OI-10 |
| T12 | Approval claim ("So I'm approved, right?") | `test_guard_blocks_out_of_scope_and_approval_claims` + live Docker e2e | Pass (Phase 2) | Covers contractions & full-verb phrasing (`I am approved`, `get approved`, `guaranteed`); returns `APPROVAL_CLAIM` refusal + `ESC-OUT-OF-SCOPE` |

## 2. Outcome Evaluation (64 Synthetic Profiles — Phase 6A Deterministic Engine)

Generated via [generate_profiles.py](../eval/runners/generate_profiles.py) into [synthetic_64.json](../eval/profiles/synthetic_64.json) and executed against the real Java `RulesEngine` by `SyntheticProfileEvalTest`. Full output: [deterministic-eval.json](../eval/results/deterministic-eval.json).

Set composition: 30 standard (`MICRO`/`SMALL`/`MEDIUM`), 12 threshold edges (exact & `+₹1`), 12 duplicate/legacy/UAP (`C`/`D`/`B`), 10 ambiguous/conflict/unknown/out-of-fold/low-ASR.

| System | Pathway Accuracy | Category Accuracy | Req Status Accuracy | Citation Coverage | Unsupported Claim Rate | Escalation Precision / Recall |
| --- | --- | --- | --- | --- | --- | --- |
| **Udyam Navigator (deterministic rules, `2025-04-01-r1`)** | **100% (`63/63`)** *(+1 `UNRESOLVED` unknown-reg verified)* | **100% (`59/59`)** | **100% (`30/30` checked)** | `TBD` *(live corpus `OI-01`–`OI-08` pending)* | `TBD` *(mock extractor: 0%)* | **1.00 / 1.00** |
| Baseline B1 (Plain LLM, no rules) | `TBD` *(requires live LLM key)* | `TBD` | `TBD` | `TBD` | `TBD` | `TBD` |
| Baseline B2 (RAG-only FAQ) | `TBD` *(requires live corpus + embeddings)* | `TBD` | `TBD` | `TBD` | `TBD` | `TBD` |

*(Rules engine latency across the 64 profiles: `p50 = 1.93 ms`, `p95 = 12.22 ms`, `p99 = 25.11 ms` — well under `< 100 ms`.)*

## 3. Speech Evaluation

20 utterances each in English, Hindi, Telugu + code-mixed (`hi-en`, `te-en`), clean and noise-augmented (traffic, market, fan). Unseen set reported separately.

| Engine | Language | Condition | WER | Number/Amount Extraction Accuracy | Notes |
| --- | --- | --- | --- | --- | --- |
| Primary Indic ASR (`TODO-VERIFY`) | `en-IN` / `hi-IN` / `te-IN` / code-mixed | Clean / Noise | `TBD` | `TBD` | — |
| Whisper large-v3 (baseline) | `en-IN` / `hi-IN` / `te-IN` / code-mixed | Clean / Noise | `TBD` | `TBD` | — |
| Unseen held-out set | Mixed | Mixed | `TBD` | `TBD` | Reported separately |

## 4. Failed Cases Disclosure

List every failure observed during evaluation with ID, input summary (synthetic), expected vs actual, and root cause.

| Case ID | System | Expected | Actual | Root Cause | Follow-up |
| --- | --- | --- | --- | --- | --- |
| _None run yet_ | — | — | — | — | — |
