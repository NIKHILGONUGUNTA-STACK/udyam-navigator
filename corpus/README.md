# Grounding Corpus

Store only **official government material** (Ministry of MSME, eGazette, Udyam Registration Portal, PIB, SIDBI, RBI) in this directory.

1. Record every downloaded file in [manifest.json](manifest.json) with:
   - `title`, `publisher`, `url`, `effective_date`, `retrieved_date`, `local_path`, and `sha256`.
2. Until a source file is downloaded and verified, keep `"verification_status": "TODO-VERIFY"`.
3. Never treat unofficial blogs or summaries as authoritative regulation.
4. Before every demo, re-check `udyamregistration.gov.in` for new notices, update `manifest.json`, and bump the version in `/rules/udyam.yaml` if any rule changes.
