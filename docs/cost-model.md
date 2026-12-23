# Cost Model & Latency Budget

> Status: **Template — awaiting measured runs (Phase 6)**. Do not populate with unverified pricing.

## 1. Working Targets (from Build Brief Section 11.4)

| Metric | Working Target | Measured | Status |
| --- | --- | --- | --- |
| ASR partial result latency | < 1.0 s | `TBD` | Not measured |
| End-to-end voice turn latency | < 3.0 s | `TBD` | Not measured |
| Rules engine evaluation | < 100 ms | **p50 1.93 ms / p95 12.22 ms** (`64`-profile run) | **Pass** |
| LLM cost per session | < ₹5.00 | `TBD` | Not measured |

## 2. Per-Session Cost Formula

```text
cost_per_session =
    asr_minutes * asr_rate_per_min
  + (llm_input_tokens / 1e6) * input_rate_per_mtok
  + (llm_output_tokens / 1e6) * output_rate_per_mtok
  + (embedding_tokens / 1e6) * embedding_rate_per_mtok
  + tts_chars * tts_rate_per_char
  + hosting_share_per_session
```

## 3. Unit Rate Assumptions (`TODO-VERIFY` before reporting)

| Component | Provider / Model | Unit | Rate (INR/USD) | Source / Date |
| --- | --- | --- | --- | --- |
| ASR (Primary) | `TODO-VERIFY` (Bhashini / AI4Bharat) | per minute | `TODO-VERIFY` | `TBD` |
| ASR (Baseline) | Whisper large-v3 | per minute | `TODO-VERIFY` | `TBD` |
| LLM (Extraction) | `TODO-VERIFY-PIN-MODEL-ID` | per 1M input / output tokens | `TODO-VERIFY` | `TBD` |
| LLM (Explanation) | `TODO-VERIFY-PIN-MODEL-ID` | per 1M input / output tokens | `TODO-VERIFY` | `TBD` |
| LLM (Guard) | `TODO-VERIFY-PIN-MODEL-ID` | per 1M input / output tokens | `TODO-VERIFY` | `TBD` |
| Embeddings | `TODO-VERIFY` | per 1M tokens | `TODO-VERIFY` | `TBD` |
| TTS | `TODO-VERIFY` (Bhashini / Browser fallback ₹0) | per 1K chars | `TODO-VERIFY` | `TBD` |
| Hosting share | Local Docker / Render + Neon | per session | `TODO-VERIFY` | `TBD` |

## 4. Measured Per-Turn Latency Breakdown (Phase 6)

| Stage | p50 (ms) | p95 (ms) | Notes |
| --- | --- | --- | --- |
| ASR | `TBD` | `TBD` | — |
| Fact extraction | `TBD` | `TBD` | — |
| Deterministic rules engine | `TBD` | `TBD` | Target < 100 ms |
| Retrieval (pgvector) | `TBD` | `TBD` | — |
| Grounded explanation | `TBD` | `TBD` | — |
| TTS | `TBD` | `TBD` | — |
| **Total turn** | `TBD` | `TBD` | Target < 3,000 ms |
