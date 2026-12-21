"""Deterministic Indic & English spoken amount normalizer to INR integers.

Examples:
  "14 cr" -> 140_000_000
  "2.5 crore" -> 25_000_000
  "ek crore chaar lakh" -> 10_400_000
  "pathi lakshalu" -> 1_000_000
  "80 lakh" -> 8_000_000
Always surface extracted numeric amounts back to the owner for confirmation (Section 0 Rule 8).
"""

from __future__ import annotations

import re

CRORE = 10_000_000
LAKH = 100_000
THOUSAND = 1_000

_WORD_NUMBERS: dict[str, float] = {
    # English
    "zero": 0,
    "one": 1,
    "two": 2,
    "three": 3,
    "four": 4,
    "five": 5,
    "six": 6,
    "seven": 7,
    "eight": 8,
    "nine": 9,
    "ten": 10,
    "fifteen": 15,
    "twenty": 20,
    "thirty": 30,
    "forty": 40,
    "fifty": 50,
    "hundred": 100,
    "half": 0.5,
    # Hindi transliterations
    "ek": 1,
    "do": 2,
    "teen": 3,
    "chaar": 4,
    "char": 4,
    "paanch": 5,
    "panch": 5,
    "chhe": 6,
    "saat": 7,
    "aath": 8,
    "nau": 9,
    "das": 10,
    "dedh": 1.5,
    "dhai": 2.5,
    "aadha": 0.5,
    # Telugu transliterations (common forms)
    "okati": 1,
    "oka": 1,
    "rendu": 2,
    "moodu": 3,
    "nalugu": 4,
    "aidu": 5,
    "aaru": 6,
    "edu": 7,
    "enimidi": 8,
    "tommidi": 9,
    "padi": 10,
    "pathi": 10,
    "iravai": 20,
    "muppai": 30,
    "nalabhai": 40,
    "yabhai": 50,
}

_UNIT_PATTERNS = [
    (r"(?:crores?|cr\.?|kotlu|koti|kodi|karod|karor)", CRORE),
    (r"(?:lakhs?|lacs?|lakshalu|laksha|lakh)", LAKH),
    (r"(?:thousands?|hazaar|hazar|veelu|vela)", THOUSAND),
]

_UNIT_GROUP = "|".join(p for p, _ in _UNIT_PATTERNS)
_NUMBER_TOKEN = r"(?:\d+(?:\.\d+)?|" + "|".join(sorted(_WORD_NUMBERS, key=len, reverse=True)) + r")"
_CHUNK_RE = re.compile(rf"\b({_NUMBER_TOKEN})\s*({_UNIT_GROUP})\b", re.IGNORECASE)


def _token_to_float(token: str) -> float | None:
    t = token.lower()
    if t in _WORD_NUMBERS:
        return _WORD_NUMBERS[t]
    try:
        return float(t)
    except ValueError:
        return None


def _unit_multiplier(unit: str) -> int:
    u = unit.lower()
    for pattern, mult in _UNIT_PATTERNS:
        if re.fullmatch(pattern, u, re.IGNORECASE):
            return mult
    return 1


def extract_inr_amounts(text: str) -> list[int]:
    """Return all normalized INR integer amounts matched in text, in appearance order."""
    matches = list(_CHUNK_RE.finditer(text))
    if not matches:
        return []

    amounts: list[int] = []
    idx = 0
    while idx < len(matches):
        m = matches[idx]
        val = _token_to_float(m.group(1))
        mult = _unit_multiplier(m.group(2))
        if val is None:
            idx += 1
            continue
        total = val * mult
        # Combine adjacent descending Indian units (e.g., "ek crore chaar lakh").
        while idx + 1 < len(matches):
            nxt = matches[idx + 1]
            gap = text[m.end() : nxt.start()].strip().lower()
            nxt_mult = _unit_multiplier(nxt.group(2))
            if gap in ("", "and", "aur", "mariyu") and nxt_mult < mult:
                nxt_val = _token_to_float(nxt.group(1))
                if nxt_val is not None:
                    total += nxt_val * nxt_mult
                    m = nxt
                    mult = nxt_mult
                    idx += 1
                    continue
            break
        amounts.append(round(total))
        idx += 1
    return amounts


def parse_single_inr_amount(text: str) -> int | None:
    amounts = extract_inr_amounts(text)
    return amounts[0] if amounts else None
