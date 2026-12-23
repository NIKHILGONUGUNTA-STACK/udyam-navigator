"""Domain vocabulary boost terms for Udyam Navigator ASR providers (Section 6.3).

Passed as keyterm prompts / hints to swappable ASR engines so Indian business terms,
amounts, and acronyms survive code-mixed Telugu-English and Hindi-English speech.
"""

from __future__ import annotations

DOMAIN_VOCABULARY: dict[str, list[str]] = {
    "en": [
        "Udyam",
        "Udyam registration",
        "UAM",
        "Udyog Aadhaar",
        "EM-II",
        "PAN",
        "GSTIN",
        "NIC code",
        "turnover",
        "investment",
        "crore",
        "lakh",
        "plant and machinery",
        "equipment",
        "micro",
        "small",
        "medium",
        "proprietorship",
        "partnership",
        "LLP",
        "Udyam Assist Platform",
    ],
    "hi": [
        "उद्यम",
        "उद्योग आधार",
        "पैन",
        "जीएसटी",
        "टर्नओवर",
        "निवेश",
        "करोड़",
        "लाख",
        "प्लांट और मशीनरी",
        "माइक्रो",
        "स्मॉल",
        "मीडियम",
        "प्रोपराइटरशिप",
    ],
    "te": [
        "ఉద్యమ్",
        "ఉద్యోగ్ ఆధార్",
        "పాన్",
        "జీఎస్టీ",
        "టర్నోవర్",
        "పెట్టుబడి",
        "కోట్లు",
        "కోటి",
        "లక్షలు",
        "ప్లాంట్ అండ్ మెషినరీ",
        "మైక్రో",
        "స్మాల్",
        "మీడియం",
        "ప్రొప్రైటర్‌షిప్",
    ],
}


def build_vocab_prompt(language: str | None = None) -> str:
    """Return a concise keyterm bias prompt tailored to the active/code-mixed language."""
    terms: list[str] = list(DOMAIN_VOCABULARY["en"])
    lang = (language or "").lower()
    if lang.startswith("hi"):
        terms.extend(DOMAIN_VOCABULARY["hi"])
    elif lang.startswith("te"):
        terms.extend(DOMAIN_VOCABULARY["te"])
    else:
        terms.extend(DOMAIN_VOCABULARY["hi"][:6])
        terms.extend(DOMAIN_VOCABULARY["te"][:6])
    return ", ".join(dict.fromkeys(terms))
