"""Passage retrieval backed by PostgreSQL + pgvector (or in-memory store for unit tests)."""

from __future__ import annotations

import logging
import math
from abc import ABC, abstractmethod
from dataclasses import dataclass

from app.corpus_ingest import ChunkRecord
from app.embeddings import EmbeddingAdapter

logger = logging.getLogger("udyam-retrieval")


@dataclass(frozen=True)
class RetrievedPassage:
    id: str
    source_id: str
    title: str
    url: str
    text: str
    page: int | None
    score: float
    verification_status: str


def _cosine(a: list[float], b: list[float]) -> float:
    dot = sum(x * y for x, y in zip(a, b, strict=True))
    na = math.sqrt(sum(x * x for x in a))
    nb = math.sqrt(sum(y * y for y in b))
    if na == 0.0 or nb == 0.0:
        return 0.0
    return dot / (na * nb)


class PassageStore(ABC):
    @abstractmethod
    def retrieve(
        self,
        query: str,
        top_k: int = 3,
        min_score: float = 0.25,
        source_id: str | None = None,
        include_unverified: bool = False,
    ) -> list[RetrievedPassage]:
        raise NotImplementedError

    @abstractmethod
    def chunk_count(self) -> int:
        raise NotImplementedError


class InMemoryPassageStore(PassageStore):
    def __init__(self, chunks: list[ChunkRecord], embedder: EmbeddingAdapter) -> None:
        self._embedder = embedder
        self._items = list(zip(chunks, embedder.embed_texts([c.chunk_text for c in chunks]), strict=True))

    def chunk_count(self) -> int:
        return len(self._items)

    def retrieve(
        self,
        query: str,
        top_k: int = 3,
        min_score: float = 0.25,
        source_id: str | None = None,
        include_unverified: bool = False,
    ) -> list[RetrievedPassage]:
        qvec = self._embedder.embed_query(query)
        scored: list[RetrievedPassage] = []
        for chunk, cvec in self._items:
            if source_id and chunk.source_id != source_id:
                continue
            if not include_unverified and chunk.verification_status != "VERIFIED":
                continue
            score = _cosine(qvec, cvec)
            if score >= min_score:
                scored.append(
                    RetrievedPassage(
                        id=chunk.id,
                        source_id=chunk.source_id,
                        title=chunk.title,
                        url=chunk.url,
                        text=chunk.chunk_text,
                        page=chunk.page_number,
                        score=round(score, 4),
                        verification_status=chunk.verification_status,
                    )
                )
        scored.sort(key=lambda p: p.score, reverse=True)
        return scored[: max(1, top_k)]


class PgVectorPassageStore(PassageStore):
    """Queries PostgreSQL corpus_chunks using pgvector cosine similarity + source filters."""

    def __init__(self, pg_dsn: str, embedder: EmbeddingAdapter) -> None:
        self._pg_dsn = pg_dsn
        self._embedder = embedder

    def chunk_count(self) -> int:
        if not self._pg_dsn:
            return 0
        import psycopg

        try:
            with psycopg.connect(self._pg_dsn, connect_timeout=3) as conn, conn.cursor() as cur:
                cur.execute("SELECT COUNT(*) FROM corpus_chunks")
                row = cur.fetchone()
                return int(row[0]) if row else 0
        except (psycopg.Error, OSError) as ex:
            logger.warning("Could not count corpus_chunks: %s", ex)
            return 0

    def retrieve(
        self,
        query: str,
        top_k: int = 3,
        min_score: float = 0.25,
        source_id: str | None = None,
        include_unverified: bool = False,
    ) -> list[RetrievedPassage]:
        if not self._pg_dsn or not (query or "").strip():
            return []

        import psycopg
        from pgvector import Vector
        from pgvector.psycopg import register_vector

        qvec = Vector(self._embedder.embed_query(query))
        clauses = ["embedding IS NOT NULL"]
        params: list[object] = [qvec]
        if source_id:
            clauses.append("source_id = %s")
            params.append(source_id)
        if not include_unverified:
            clauses.append("verification_status = 'VERIFIED'")
        where_sql = " AND ".join(clauses)
        params.extend([qvec, max(1, min(top_k, 20))])

        sql = f"""
            SELECT id, source_id, title, url, chunk_text, page_number,
                   verification_status,
                   1.0 - (embedding <=> %s::vector) AS score
            FROM corpus_chunks
            WHERE {where_sql}
            ORDER BY embedding <=> %s::vector ASC
            LIMIT %s
        """
        try:
            with psycopg.connect(self._pg_dsn, connect_timeout=3) as conn:
                register_vector(conn)
                with conn.cursor() as cur:
                    cur.execute(sql, params)
                    rows = cur.fetchall()
        except (psycopg.Error, OSError) as ex:
            logger.warning("pgvector retrieval failed (failing safe to 0 passages): %s", ex)
            return []

        results: list[RetrievedPassage] = []
        for row in rows:
            score = float(row[7])
            if score >= min_score:
                results.append(
                    RetrievedPassage(
                        id=str(row[0]),
                        source_id=str(row[1]),
                        title=str(row[2]),
                        url=str(row[3]),
                        text=str(row[4]),
                        page=int(row[5]) if row[5] is not None else None,
                        score=round(score, 4),
                        verification_status=str(row[6]),
                    )
                )
        return results
