"""Deterministic Indic & English spoken amount normalizer to INR integers.

Supports:
  - English / code-mixed digits & units: "14 cr", "2.5 crore", "80 lakh", "₹10.01 cr"
  - Indian comma formatting: "₹1,40,00,000", "10,00,00,000"
  - Hindi transliterations & Devanagari: "ek crore chaar lakh", "dedh crore", "8 करोड़ 50 लाख"
  - Telugu transliterations & Telugu script: "pathi lakshalu", "rendu kotlu", "1 కోటి 40 లక్షలు"
Always surface extracted numeric amounts back to the owner for confirmation (Section 0 Rule 8).
"""

from __future__ import annotations

import re

CRORE = 10_000_000
LAKH = 100_000
THOUSAND = 1_000

_INDIC_DIGIT_TABLE = str.maketrans(
    "०१२३४५६७८९౦౧౨౩౪౫౬౭౮౯",
    "01234567890123456789",
)

_WORD_NUMBERS: dict[str, float] = {
    # English
    "zero": 0, "one": 1, "two": 2, "three": 3, "four": 4, "five": 5,
    "six": 6, "seven": 7, "eight": 8, "nine": 9, "ten": 10,
    "eleven": 11, "twelve": 12, "fifteen": 15, "twenty": 20,
    "twentyfive": 25, "thirty": 30, "forty": 40, "fifty": 50,
    "hundred": 100, "half": 0.5,
    # Hindi transliterations
    "ek": 1, "do": 2, "teen": 3, "chaar": 4, "char": 4, "paanch": 5,
    "panch": 5, "chhe": 6, "saat": 7, "aath": 8, "nau": 9, "das": 10,
    "dedh": 1.5, "dhai": 2.5, "aadha": 0.5,
    # Hindi Devanagari words
    "एक": 1, "दो": 2, "तीन": 3, "चार": 4, "पांच": 5, "पाँच": 5,
    "छह": 6, "सात": 7, "आठ": 8, "नौ": 9, "दस": 10, "डेढ़": 1.5, "ढाई": 2.5,
    # Telugu transliterations
    "okati": 1, "oka": 1, "rendu": 2, "moodu": 3, "nalugu": 4,
    "aidu": 5, "aaru": 6, "edu": 7, "enimidi": 8, "tommidi": 9,
    "padi": 10, "pathi": 10, "iravai": 20, "muppai": 30, "nalabhai": 40, "yabhai": 50,
    # Telugu script words
    "ఒక": 1, "ఒకటి": 1, "రెండు": 2, "మూడు": 3, "నాలుగు": 4,
    "ఐదు": 5, "ఆరు": 6, "ఏడు": 7, "ఎనిమిది": 8, "తొమ్మిది": 9, "పది": 10,
}

_UNIT_PATTERNS = [
    (r"(?:crores?|cr\.?|kotlu|koti|kodi|karod|karor|करोड़|करोड|కోట్లు|కోట్ల|కోటి)", CRORE),
    (r"(?:lakhs?|lacs?|lakshalu|laksha|lakh|लाख|లక్షలు|లక్షల|లక్ష)", LAKH),
    (r"(?:thousands?|hazaar|hazar|veelu|vela|हज़ार|हजार|వేలు|వేల)", THOUSAND),
]

_UNIT_GROUP = "|".join(p for p, _ in _UNIT_PATTERNS)
_WORD_GROUP = "|".join(re.escape(w) for w in sorted(_WORD_NUMBERS, key=len, reverse=True))
_NUMBER_TOKEN = rf"(?:\d+(?:,\d+)*(?:\.\d+)?|(?:{_WORD_GROUP}))"
# Note: avoid \b around Indic script characters where Python regex word boundaries differ.
_CHUNK_RE = re.compile(
    rf"(?<![\w\u0900-\u097F\u0C00-\u0C7F])({_NUMBER_TOKEN})\s*({_UNIT_GROUP})(?![A-Za-z0-9])",
    re.IGNORECASE,
)
_INDIAN_COMMA_INR_RE = re.compile(
    r"(?:₹|rs\.?\s*)?\b(\d{1,3}(?:,\d{2}){1,4},\d{3})\b",
    re.IGNORECASE,
)


def _normalize_digits(text: str) -> str:
    return (text or "").translate(_INDIC_DIGIT_TABLE)


def _token_to_float(token: str) -> float | None:
    t = token.lower().replace(",", "")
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
    normalized = _normalize_digits(text)
    matches = list(_CHUNK_RE.finditer(normalized))
    amounts: list[int] = []

    if matches:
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
                gap = normalized[m.end() : nxt.start()].strip().lower()
                nxt_mult = _unit_multiplier(nxt.group(2))
                if gap in ("", "and", "aur", "mariyu", "और", "మరియు") and nxt_mult < mult:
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

    # Fallback: Indian-grouped raw rupee figures like "₹1,40,00,000" or "10,00,00,000".
    for m in _INDIAN_COMMA_INR_RE.finditer(normalized):
        raw = m.group(1).replace(",", "")
        try:
            amounts.append(int(raw))
        except ValueError:
            continue
    return amounts


def parse_single_inr_amount(text: str) -> int | None:
    amounts = extract_inr_amounts(text)
    return amounts[0] if amounts else None
