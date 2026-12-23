"""Swappable embedding adapter interface (Section 5.2 & OI-10).

In offline mock mode, produces deterministic L2-normalized feature-hashed vectors so the full
pgvector retrieval pipeline can be tested without external API calls. Never claim mock vectors
are semantic neural embeddings — pin a real provider/model via env vars for live grounding.
"""

from __future__ import annotations

import hashlib
import math
import re
from abc import ABC, abstractmethod

_TOKEN_RE = re.compile(r"[a-z0-9\u0900-\u097F\u0C00-\u0C7F]+", re.IGNORECASE)
_STOPWORDS = frozenset({
    "the", "and", "for", "with", "that", "this", "from", "are", "was", "were", "have", "has",
    "not", "but", "you", "your", "can", "will", "into", "about", "what", "how", "does", "all",
    "its", "their", "they", "which", "when", "where", "who", "may", "must", "shall", "under",
})


class EmbeddingAdapter(ABC):
    provider_name: str
    dimension: int

    @abstractmethod
    def embed_texts(self, texts: list[str]) -> list[list[float]]:
        raise NotImplementedError

    def embed_query(self, text: str) -> list[float]:
        return self.embed_texts([text])[0]


class DeterministicHashEmbeddingAdapter(EmbeddingAdapter):
    """Feature-hashed bag-of-tokens + character trigram unit vectors (offline dev/test only)."""

    provider_name = "mock"

    def __init__(self, dimension: int = 1024) -> None:
        if dimension <= 0:
            raise ValueError("embedding dimension must be positive")
        self.dimension = dimension

    def embed_texts(self, texts: list[str]) -> list[list[float]]:
        return [self._embed_one(t) for t in texts]

    def _embed_one(self, text: str) -> list[float]:
        vec = [0.0] * self.dimension
        tokens = [
            tok.lower()
            for tok in _TOKEN_RE.findall(text or "")
            if len(tok) > 1 and tok.lower() not in _STOPWORDS
        ]
        for tok in tokens:
            self._add_feature(vec, f"w:{tok}", 2.0)
            if len(tok) >= 4:
                for i in range(len(tok) - 2):
                    self._add_feature(vec, f"c:{tok[i : i + 3]}", 0.5)
        norm = math.sqrt(sum(v * v for v in vec))
        if norm > 0.0:
            inv = 1.0 / norm
            return [v * inv for v in vec]
        return vec

    def _add_feature(self, vec: list[float], feat: str, weight: float) -> None:
        digest = hashlib.blake2b(feat.encode("utf-8"), digest_size=8).digest()
        idx = int.from_bytes(digest[:4], "big") % self.dimension
        sign = 1.0 if (digest[4] & 1) == 0 else -1.0
        vec[idx] += sign * weight


def build_embedding_adapter(provider: str, dimension: int = 1024) -> EmbeddingAdapter:
    if provider == "mock":
        return DeterministicHashEmbeddingAdapter(dimension=dimension)
    raise NotImplementedError(
        f"Embedding provider '{provider}' is not wired yet (see docs/open-items.md OI-10). "
        "Set EMBEDDING_PROVIDER=mock for offline dev/tests."
    )
