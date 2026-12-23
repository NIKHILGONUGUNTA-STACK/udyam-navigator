"""Official corpus manifest loader, SHA-256 verifier, chunker, and pgvector ingester.

Policy (Section 0 Rule 1 & Section 7):
- Only ingest sources listed in corpus/manifest.json.
- Verify SHA-256 checksums before accepting any local file.
- By default, skip entries whose verification_status != "VERIFIED" so unverified TODO-VERIFY
  material is never silently served as authoritative government guidance.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import logging
import re
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from app.config import settings
from app.embeddings import EmbeddingAdapter, build_embedding_adapter

logger = logging.getLogger("udyam-corpus-ingest")


@dataclass(frozen=True)
class ChunkRecord:
    id: str
    source_id: str
    title: str
    url: str
    page_number: int | None
    chunk_text: str
    checksum: str
    retrieved_date: str | None
    verification_status: str
    effective_date: str | None


def compute_sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for block in iter(lambda: f.read(65536), b""):
            h.update(block)
    return h.hexdigest()


def load_manifest(corpus_dir: Path) -> dict[str, Any]:
    manifest_path = corpus_dir / "manifest.json"
    if not manifest_path.is_file():
        raise FileNotFoundError(f"Corpus manifest not found: {manifest_path}")
    return json.loads(manifest_path.read_text(encoding="utf-8"))


def chunk_text(text: str, max_chars: int = 900, overlap_chars: int = 120) -> list[str]:
    cleaned = re.sub(r"\s+", " ", (text or "")).strip()
    if not cleaned:
        return []
    if max_chars <= overlap_chars:
        raise ValueError("max_chars must be greater than overlap_chars")
    chunks: list[str] = []
    start = 0
    n = len(cleaned)
    while start < n:
        end = min(n, start + max_chars)
        if end < n:
            boundary = cleaned.rfind(". ", start + max_chars // 2, end)
            if boundary == -1:
                boundary = cleaned.rfind(" ", start + max_chars // 2, end)
            if boundary > start:
                end = boundary + 1
        piece = cleaned[start:end].strip()
        if piece:
            chunks.append(piece)
        if end >= n:
            break
        start = max(start + 1, end - overlap_chars)
    return chunks


def extract_pages(file_path: Path) -> list[tuple[int | None, str]]:
    suffix = file_path.suffix.lower()
    if suffix == ".pdf":
        from pypdf import PdfReader

        reader = PdfReader(str(file_path))
        return [(idx + 1, (page.extract_text() or "")) for idx, page in enumerate(reader.pages)]
    if suffix in (".txt", ".md"):
        return [(1, file_path.read_text(encoding="utf-8"))]
    raise ValueError(f"Unsupported corpus file type '{suffix}' for {file_path}")


def build_chunks_from_manifest(
    corpus_dir: Path,
    include_unverified: bool = False,
    max_chars: int = 900,
    overlap_chars: int = 120,
) -> tuple[list[ChunkRecord], list[str]]:
    """Validate manifest entries, verify SHA-256, and produce ChunkRecords + skip reasons."""
    manifest = load_manifest(corpus_dir)
    chunks: list[ChunkRecord] = []
    skipped: list[str] = []

    for src in manifest.get("sources", []):
        source_id = str(src.get("id", "")).strip()
        status = str(src.get("verification_status", "TODO-VERIFY")).strip()
        local_rel = src.get("local_path")
        expected_sha = src.get("sha256")

        if not source_id:
            skipped.append("skipped entry with missing id")
            continue
        if status != "VERIFIED" and not include_unverified:
            skipped.append(f"{source_id}: verification_status={status}")
            continue
        if not local_rel:
            skipped.append(f"{source_id}: local_path not set")
            continue

        file_path = (corpus_dir / str(local_rel)).resolve()
        if not file_path.is_file() or corpus_dir.resolve() not in file_path.parents:
            skipped.append(f"{source_id}: invalid or missing local_path '{local_rel}'")
            continue

        actual_sha = compute_sha256(file_path)
        if not expected_sha or expected_sha.lower() != actual_sha.lower():
            raise ValueError(
                f"SHA-256 mismatch for {source_id}: expected={expected_sha} actual={actual_sha}"
            )

        title = str(src.get("title", "")).strip()
        url = str(src.get("url", "TODO-VERIFY")).strip()
        retrieved_date = src.get("retrieved_date")
        effective_date = src.get("effective_date")

        for page_num, page_text in extract_pages(file_path):
            for idx, piece in enumerate(chunk_text(page_text, max_chars, overlap_chars)):
                chunk_id = f"{source_id}-p{page_num or 0}-c{idx}"
                chunks.append(
                    ChunkRecord(
                        id=chunk_id,
                        source_id=source_id,
                        title=title,
                        url=url,
                        page_number=page_num,
                        chunk_text=piece,
                        checksum=actual_sha,
                        retrieved_date=retrieved_date,
                        verification_status=status,
                        effective_date=effective_date,
                    )
                )
    return chunks, skipped


def upsert_chunks_pgvector(
    pg_dsn: str,
    chunks: list[ChunkRecord],
    embedder: EmbeddingAdapter,
) -> int:
    if not chunks:
        return 0
    if not pg_dsn:
        raise ValueError("PG_DSN is required to ingest chunks into PostgreSQL/pgvector")

    import psycopg
    from pgvector import Vector
    from pgvector.psycopg import register_vector

    vectors = [Vector(v) for v in embedder.embed_texts([c.chunk_text for c in chunks])]
    with psycopg.connect(pg_dsn) as conn:
        register_vector(conn)
        with conn.cursor() as cur:
            for chunk, vec in zip(chunks, vectors, strict=True):
                cur.execute(
                    """
                    INSERT INTO corpus_chunks (
                        id, source_id, title, url, page_number, chunk_text,
                        embedding, checksum, retrieved_date, verification_status, effective_date
                    )
                    VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
                    ON CONFLICT (id) DO UPDATE SET
                        title = EXCLUDED.title,
                        url = EXCLUDED.url,
                        page_number = EXCLUDED.page_number,
                        chunk_text = EXCLUDED.chunk_text,
                        embedding = EXCLUDED.embedding,
                        checksum = EXCLUDED.checksum,
                        retrieved_date = EXCLUDED.retrieved_date,
                        verification_status = EXCLUDED.verification_status,
                        effective_date = EXCLUDED.effective_date
                    """,
                    (
                        chunk.id,
                        chunk.source_id,
                        chunk.title,
                        chunk.url,
                        chunk.page_number,
                        chunk.chunk_text,
                        vec,
                        chunk.checksum,
                        chunk.retrieved_date,
                        chunk.verification_status,
                        chunk.effective_date,
                    ),
                )
        conn.commit()
    return len(chunks)


def main() -> None:
    parser = argparse.ArgumentParser(description="Ingest verified official corpus files into pgvector")
    parser.add_argument("--corpus-dir", default=settings.corpus_dir)
    parser.add_argument("--include-unverified", action="store_true")
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()

    chunks, skipped = build_chunks_from_manifest(
        Path(args.corpus_dir),
        include_unverified=args.include_unverified,
    )
    print(f"Prepared {len(chunks)} chunks; skipped {len(skipped)} manifest entries.")
    for s in skipped:
        print(f"  - SKIP {s}")

    if not args.dry_run and chunks:
        embedder = build_embedding_adapter(settings.embedding_provider, settings.embedding_dimension)
        count = upsert_chunks_pgvector(settings.pg_dsn, chunks, embedder)
        print(f"Upserted {count} chunks into PostgreSQL pgvector.")


if __name__ == "__main__":
    main()
