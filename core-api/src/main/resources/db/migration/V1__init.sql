-- Initial schema for Udyam Navigator (PostgreSQL 16 + pgvector)
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE IF NOT EXISTS sessions (
    id              UUID PRIMARY KEY,
    language        VARCHAR(16) NOT NULL DEFAULT 'en',
    workflow_state  VARCHAR(32) NOT NULL DEFAULT 'STARTED',
    business_label  VARCHAR(255),
    rules_version   VARCHAR(64) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS session_facts (
    session_id      UUID NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,
    fact_key        VARCHAR(128) NOT NULL,
    fact_value_json JSONB,
    source          VARCHAR(16) NOT NULL,
    confidence      DOUBLE PRECISION NOT NULL CHECK (confidence >= 0.0 AND confidence <= 1.0),
    confirmed       BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (session_id, fact_key)
);

-- Immutable audit trail (append-only)
CREATE TABLE IF NOT EXISTS audit_records (
    id              UUID PRIMARY KEY,
    session_id      UUID NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,
    event_time      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    event_type      VARCHAR(64) NOT NULL,
    facts_snapshot  JSONB NOT NULL,
    rules_version   VARCHAR(64) NOT NULL,
    rule_ids        JSONB NOT NULL DEFAULT '[]'::jsonb,
    sources         JSONB NOT NULL DEFAULT '[]'::jsonb,
    status_changes  JSONB NOT NULL DEFAULT '[]'::jsonb,
    escalations     JSONB NOT NULL DEFAULT '[]'::jsonb
);

CREATE INDEX IF NOT EXISTS idx_audit_records_session_time
    ON audit_records (session_id, event_time);

-- Official grounding corpus chunks for retrieval (Phase 3)
CREATE TABLE IF NOT EXISTS corpus_chunks (
    id              VARCHAR(128) PRIMARY KEY,
    source_id       VARCHAR(128) NOT NULL,
    title           TEXT NOT NULL,
    url             TEXT NOT NULL,
    page_number     INTEGER,
    chunk_text      TEXT NOT NULL,
    embedding       vector(1024),
    checksum        VARCHAR(64),
    retrieved_date  DATE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_corpus_chunks_source
    ON corpus_chunks (source_id);
