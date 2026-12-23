"""Deterministic generator for the 64-profile synthetic evaluation set (Phase 6A).

Composition (matches docs/build-brief.md Section 9):
  - 30 standard profiles (Micro/Small/Medium, manufacturing/services/trading, Pathway A)
  - 12 threshold-edge profiles (exact limits + 1 rupee across investment & turnover)
  - 12 duplicate / legacy / informal UAP profiles (Pathways C, D, B)
  - 10 ambiguous / conflict / out-of-fold profiles (Pathway E, unknown reg, T6, T10, T11)
Zero real personal data — all synthetic identifiers and figures.
"""

from __future__ import annotations

import json
from pathlib import Path
from typing import Any

CR = 10_000_000


def make_facts(**overrides: Any) -> dict[str, dict[str, Any]]:
    base: dict[str, Any] = {
        "existing_registration_status": "none",
        "entity_type": "proprietorship",
        "has_pan": "true",
        "has_gstin": "true",
        "activity_type": "manufacturing",
        "investment_inr": 8_000_000,
        "turnover_inr": 60_000_000,
        "signatory_mobile_linked_to_aadhaar": "yes",
        "is_informal": False,
    }
    base.update(overrides)
    return {
        k: {"value": v, "source": "manual", "confidence": 1.0, "confirmed": True}
        for k, v in base.items()
    }


def build_profiles() -> list[dict[str, Any]]:
    profiles: list[dict[str, Any]] = []

    # 30 standard profiles (10 MICRO, 10 SMALL, 10 MEDIUM across entity/activity types)
    entities = ["proprietorship", "partnership", "huf", "company", "llp"]
    activities = ["manufacturing", "services", "trading"]
    for i in range(10):
        profiles.append({
            "id": f"STD-MICRO-{i + 1:02d}",
            "group": "standard",
            "facts": make_facts(
                entity_type=entities[i % len(entities)],
                activity_type=activities[i % len(activities)],
                investment_inr=(i + 1) * 2_000_000,
                turnover_inr=(i + 1) * 9_000_000,
            ),
            "flags": {},
            "expected": {
                "status": "EVALUATED",
                "pathway": "A",
                "category": "MICRO",
                "req_statuses": {
                    "REQ-ACTIVITY-NIC": "CONDITIONAL" if activities[i % len(activities)] == "trading" else "APPLICABLE",
                    "REQ-PAN": "APPLICABLE",
                },
            },
        })
    for i in range(10):
        profiles.append({
            "id": f"STD-SMALL-{i + 1:02d}",
            "group": "standard",
            "facts": make_facts(
                entity_type=entities[i % len(entities)],
                activity_type=activities[i % len(activities)],
                investment_inr=30_000_000 + i * 20_000_000,
                turnover_inr=120_000_000 + i * 80_000_000,
            ),
            "flags": {},
            "expected": {"status": "EVALUATED", "pathway": "A", "category": "SMALL"},
        })
    for i in range(10):
        profiles.append({
            "id": f"STD-MED-{i + 1:02d}",
            "group": "standard",
            "facts": make_facts(
                entity_type=entities[i % len(entities)],
                activity_type=activities[i % len(activities)],
                investment_inr=300_000_000 + i * 80_000_000,
                turnover_inr=1_200_000_000 + i * 350_000_000,
            ),
            "flags": {},
            "expected": {"status": "EVALUATED", "pathway": "A", "category": "MEDIUM"},
        })

    # 12 threshold-edge profiles
    edges = [
        ("EDGE-INV-MI", 25_000_000, 1 * CR, "A", "MICRO"),
        ("EDGE-INV-MI-PLUS1", 25_000_001, 1 * CR, "A", "SMALL"),
        ("EDGE-INV-SM", 250_000_000, 1 * CR, "A", "SMALL"),
        ("EDGE-INV-SM-PLUS1", 250_000_001, 1 * CR, "A", "MEDIUM"),
        ("EDGE-INV-MD", 1_250_000_000, 1 * CR, "A", "MEDIUM"),
        ("EDGE-INV-MD-PLUS1", 1_250_000_001, 1 * CR, "E", "ABOVE_MEDIUM"),
        ("EDGE-TO-MI", 1 * CR, 100_000_000, "A", "MICRO"),
        ("EDGE-TO-MI-PLUS1", 1 * CR, 100_000_001, "A", "SMALL"),
        ("EDGE-TO-SM", 1 * CR, 1_000_000_000, "A", "SMALL"),
        ("EDGE-TO-SM-PLUS1", 1 * CR, 1_000_000_001, "A", "MEDIUM"),
        ("EDGE-TO-MD", 1 * CR, 5_000_000_000, "A", "MEDIUM"),
        ("EDGE-TO-MD-PLUS1", 1 * CR, 5_000_000_001, "E", "ABOVE_MEDIUM"),
    ]
    for pid, inv, to, path, cat in edges:
        profiles.append({
            "id": pid,
            "group": "threshold_edge",
            "facts": make_facts(investment_inr=inv, turnover_inr=to),
            "flags": {},
            "expected": {
                "status": "EVALUATED",
                "pathway": path,
                "category": cat,
                "must_escalate": ["ESC-OUTSIDE-MSME"] if path == "E" else [],
            },
        })

    # 12 duplicate / legacy / informal UAP profiles
    for i in range(4):
        profiles.append({
            "id": f"DUP-UDYAM-{i + 1:02d}",
            "group": "duplicate_legacy",
            "facts": make_facts(existing_registration_status="udyam", turnover_inr=(i + 1) * 2 * CR),
            "flags": {"identifier_mismatch": True} if i == 0 else {},
            "expected": {
                "status": "EVALUATED",
                "pathway": "C",
                "category": "MICRO",
                "must_escalate": ["ESC-DUP-PAN", "ESC-ID-MISMATCH"] if i == 0 else ["ESC-DUP-PAN"],
            },
        })
    for i, leg in enumerate(("uam", "uam", "em2", "em2")):
        profiles.append({
            "id": f"LEG-{leg.upper()}-{i + 1:02d}",
            "group": "duplicate_legacy",
            "facts": make_facts(existing_registration_status=leg, turnover_inr=600 * CR if i == 3 else 5 * CR),
            "flags": {},
            "expected": {
                "status": "EVALUATED",
                "pathway": "D",
                "must_escalate": ["ESC-LEGACY-VERIFY"],
            },
        })
    for i in range(4):
        profiles.append({
            "id": f"UAP-MICRO-{i + 1:02d}",
            "group": "duplicate_legacy",
            "facts": make_facts(is_informal=True, has_pan="false", has_gstin="false", turnover_inr=(i + 1) * 5_000_000),
            "flags": {},
            "expected": {
                "status": "EVALUATED",
                "pathway": "B",
                "category": "MICRO",
                "req_statuses": {"REQ-PAN": "CONDITIONAL"},
            },
        })

    # 10 ambiguous / conflict / unknown / out-of-scope / out-of-fold profiles
    special = [
        ("AMB-EQUIP-01", make_facts(), {"ambiguity_equipment_inclusion": True}, "EVALUATED", "A", "MICRO", [], {"REQ-EQUIPMENT-CLASSIFICATION": "UNRESOLVED"}),
        ("AMB-EQUIP-02", make_facts(), {"ambiguity_equipment_inclusion": True, "ambiguity_unresolved_attempts": 2}, "EVALUATED", "A", "MICRO", ["ESC-AMBIGUITY"], {"REQ-EQUIPMENT-CLASSIFICATION": "UNRESOLVED"}),
        ("AMB-NO-PAN-01", make_facts(has_pan="false"), {}, "EVALUATED", "A", "MICRO", [], {"REQ-PAN": "UNRESOLVED"}),
        ("AMB-NO-AADHAAR-01", make_facts(signatory_mobile_linked_to_aadhaar="no"), {}, "EVALUATED", "A", "MICRO", [], {"REQ-AADHAAR-MOBILE": "UNRESOLVED"}),
        ("AMB-UNKNOWN-REG-01", make_facts(existing_registration_status="unknown"), {}, "UNRESOLVED", None, None, ["ESC-UNKNOWN-REG"], {}),
        ("CONF-VOICE-DOC-01", make_facts(turnover_inr=5 * CR), {"fact_conflict": True}, "EVALUATED", "A", "MICRO", ["ESC-CONFLICT"], {}),
        ("OOS-LOAN-01", make_facts(), {"out_of_scope_query": True}, "EVALUATED", "A", "MICRO", ["ESC-OUT-OF-SCOPE"], {}),
        ("OOF-TO-600CR", make_facts(turnover_inr=600 * CR), {}, "EVALUATED", "E", "ABOVE_MEDIUM", ["ESC-OUTSIDE-MSME"], {"REQ-PAN": "INAPPLICABLE"}),
        ("OOF-INV-200CR", make_facts(investment_inr=200 * CR, turnover_inr=5 * CR), {}, "EVALUATED", "E", "ABOVE_MEDIUM", ["ESC-OUTSIDE-MSME"], {"REQ-GSTIN": "INAPPLICABLE"}),
        ("LOW-ASR-01", make_facts(), {"low_asr_failures": 2}, "EVALUATED", "A", "MICRO", ["ESC-LOW-ASR"], {}),
    ]
    for pid, facts, flags, status, path, cat, escs, req_map in special:
        profiles.append({
            "id": pid,
            "group": "ambiguous_or_oof",
            "facts": facts,
            "flags": flags,
            "expected": {
                "status": status,
                "pathway": path,
                "category": cat,
                "must_escalate": escs,
                "req_statuses": req_map,
            },
        })

    assert len(profiles) == 64
    return profiles


def main() -> None:
    out_path = Path(__file__).resolve().parents[1] / "profiles" / "synthetic_64.json"
    out_path.parent.mkdir(parents=True, exist_ok=True)
    payload = {
        "schema_version": "1.0",
        "data_policy": "SYNTHETIC_ONLY_NO_PII",
        "rules_version": "2025-04-01-r1",
        "count": 64,
        "profiles": build_profiles(),
    }
    out_path.write_text(json.dumps(payload, indent=2), encoding="utf-8")
    print(f"Wrote {len(payload['profiles'])} synthetic evaluation profiles to {out_path}")


if __name__ == "__main__":
    main()
