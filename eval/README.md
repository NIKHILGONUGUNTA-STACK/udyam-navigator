# Evaluation Suite

Only **synthetic** or **organizer-provided** profiles may live here. Never add real Aadhaar, PAN, bank, or phone numbers.

- `profiles/` — Synthetic `BusinessProfile` test fixtures (target: 60+ profiles: ~30 standard, 10 threshold edges, 10 duplicate/legacy, 10 ambiguous or out-of-fold).
- `speech/` — Speech transcripts, noise-augmentation specs, and manifests for English, Hindi, Telugu, and code-mixed (`hi-en`, `te-en`).
- `runners/` — Outcome, speech, and baseline (`B1`, `B2`) evaluation scripts.
- `results/` — Timestamped evaluation outputs feeding [../docs/eval-report.md](../docs/eval-report.md).
