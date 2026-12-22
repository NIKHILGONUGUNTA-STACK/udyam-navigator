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

## 2. Outcome Evaluation (60+ Synthetic Profiles)

Set composition target: ~30 standard, 10 threshold edges, 10 duplicate/legacy, 10 ambiguous/out-of-fold.

| System | Pathway Accuracy | Category Accuracy | Req Status Accuracy | Citation Coverage | Unsupported Claim Rate | Escalation Precision / Recall |
| --- | --- | --- | --- | --- | --- | --- |
| **Udyam Navigator** | `TBD` | `TBD` | `TBD` | `TBD` | `TBD` (target 0%) | `TBD` |
| Baseline B1 (Plain LLM, no rules) | `TBD` | `TBD` | `TBD` | `TBD` | `TBD` | `TBD` |
| Baseline B2 (RAG-only FAQ) | `TBD` | `TBD` | `TBD` | `TBD` | `TBD` | `TBD` |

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
