import re

_LAST_KEEP = 4


def mask_identifier(value: str | None) -> str | None:
    """Mask PAN, Aadhaar-like, phone, or bank identifiers, revealing at most the last 4 chars."""
    if value is None:
        return None
    cleaned = re.sub(r"\s+", "", value.strip())
    if not cleaned:
        return ""
    if len(cleaned) <= _LAST_KEEP:
        return "*" * len(cleaned)
    return ("*" * (len(cleaned) - _LAST_KEEP)) + cleaned[-_LAST_KEEP:]


# Patterns for scrubbing identifier-like tokens in free text logs (best-effort safety net).
_PAN_RE = re.compile(r"\b([A-Z]{5}\d{4}[A-Z])\b", re.IGNORECASE)
_DIGITS_LONG_RE = re.compile(r"\b\d{9,16}\b")


def scrub_log_text(text: str) -> str:
    text = _PAN_RE.sub(lambda m: mask_identifier(m.group(1)) or "****", text)
    text = _DIGITS_LONG_RE.sub(lambda m: mask_identifier(m.group(0)) or "****", text)
    return text
