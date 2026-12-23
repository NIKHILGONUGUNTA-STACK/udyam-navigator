-- Phase 3: corpus verification metadata, HNSW vector index, and FTS index for hybrid retrieval.
ALTER TABLE corpus_chunks
    ADD COLUMN IF NOT EXISTS verification_status VARCHAR(32) NOT NULL DEFAULT 'TODO-VERIFY',
    ADD COLUMN IF NOT EXISTS effective_date VARCHAR(32);

-- Cosine distance HNSW index for pgvector retrieval at scale.
CREATE INDEX IF NOT EXISTS idx_corpus_chunks_embedding_hnsw
    ON corpus_chunks USING hnsw (embedding vector_cosine_ops);

-- Full-text search index to support lexical/hybrid retrieval fallback.
CREATE INDEX IF NOT EXISTS idx_corpus_chunks_text_fts
    ON corpus_chunks USING gin (to_tsvector('english', chunk_text));
