-- Phase 2: workflow flags, latest evaluation snapshot, and conversation messages
ALTER TABLE sessions
    ADD COLUMN IF NOT EXISTS flags_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    ADD COLUMN IF NOT EXISTS last_evaluation_json JSONB;

CREATE TABLE IF NOT EXISTS conversation_messages (
    id              UUID PRIMARY KEY,
    session_id      UUID NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,
    role            VARCHAR(16) NOT NULL CHECK (role IN ('user', 'assistant', 'system')),
    text            TEXT NOT NULL,
    language        VARCHAR(16) NOT NULL DEFAULT 'en',
    source          VARCHAR(16) NOT NULL DEFAULT 'text',
    meta_json       JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_conversation_messages_session_time
    ON conversation_messages (session_id, created_at);
