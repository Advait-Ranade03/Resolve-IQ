-- AI output lives apart from tickets: nothing here changes a ticket until a human accepts it.
CREATE TABLE ai_recommendations (
    id                    UUID PRIMARY KEY,
    ticket_id             UUID        NOT NULL REFERENCES tickets (id) ON DELETE CASCADE,
    type                  VARCHAR(20) NOT NULL CHECK (type IN ('TRIAGE', 'RESOLUTION')),
    status                VARCHAR(20) NOT NULL CHECK (status IN ('PENDING','PROCESSING','COMPLETED','FALLBACK','FAILED')),
    decision              VARCHAR(20) NOT NULL CHECK (decision IN ('PENDING','ACCEPTED','REJECTED','EDITED')),
    suggested_category    VARCHAR(40),
    suggested_priority    VARCHAR(20),
    severity              VARCHAR(20),
    suggested_team        VARCHAR(40),
    summary               TEXT,
    recommended_resolution TEXT,
    reasoning             TEXT,
    keywords              JSONB       NOT NULL DEFAULT '[]',
    possible_causes       JSONB       NOT NULL DEFAULT '[]',
    troubleshooting_steps JSONB       NOT NULL DEFAULT '[]',
    sources               JSONB       NOT NULL DEFAULT '[]',
    confidence            DOUBLE PRECISION CHECK (confidence BETWEEN 0 AND 1),
    provider              VARCHAR(60),
    model                 VARCHAR(120),
    attempts              INTEGER     NOT NULL DEFAULT 0,
    latency_ms            BIGINT,
    error_message         VARCHAR(1000),
    created_at            TIMESTAMPTZ NOT NULL,
    updated_at            TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_ai_recommendations_ticket ON ai_recommendations (ticket_id, type, created_at DESC);
CREATE INDEX ix_ai_recommendations_queue ON ai_recommendations (updated_at) WHERE status IN ('PENDING', 'PROCESSING');

-- Append-only log of what humans decided about each recommendation.
CREATE TABLE ai_feedback (
    id                UUID PRIMARY KEY,
    recommendation_id UUID        NOT NULL REFERENCES ai_recommendations (id) ON DELETE CASCADE,
    user_id           UUID        NOT NULL REFERENCES users (id),
    decision          VARCHAR(20) NOT NULL CHECK (decision IN ('ACCEPTED','REJECTED','EDITED')),
    edited_content    TEXT,
    comment           VARCHAR(1000),
    created_at        TIMESTAMPTZ NOT NULL,
    updated_at        TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_ai_feedback_recommendation ON ai_feedback (recommendation_id, created_at);

CREATE TABLE knowledge_documents (
    id            UUID PRIMARY KEY,
    title         VARCHAR(200) NOT NULL,
    file_name     VARCHAR(255) NOT NULL,
    file_type     VARCHAR(20)  NOT NULL CHECK (file_type IN ('PDF', 'TXT', 'MARKDOWN')),
    category      VARCHAR(40)  NOT NULL REFERENCES ticket_categories (code),
    audience      VARCHAR(20)  NOT NULL CHECK (audience IN ('EVERYONE', 'SUPPORT_ONLY')),
    content       TEXT         NOT NULL,
    checksum      VARCHAR(64)  NOT NULL UNIQUE,
    size_bytes    BIGINT       NOT NULL,
    status        VARCHAR(20)  NOT NULL CHECK (status IN ('PENDING','PROCESSING','INDEXED','FAILED')),
    chunk_count   INTEGER      NOT NULL DEFAULT 0,
    error_message VARCHAR(1000),
    uploaded_by   UUID REFERENCES users (id),
    indexed_at    TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL
);

-- Two vectors per row. They come from different embedding spaces and are never compared with
-- each other:
--   semantic_embedding : produced by the configured model (Ollama). NULL until it is available.
--   lexical_embedding  : produced in-process by feature hashing. Always present, so search keeps
--                        working while the model is offline.
CREATE TABLE knowledge_chunks (
    id                 UUID PRIMARY KEY,
    document_id        UUID        NOT NULL REFERENCES knowledge_documents (id) ON DELETE CASCADE,
    chunk_index        INTEGER     NOT NULL,
    heading            VARCHAR(300),
    content            TEXT        NOT NULL,
    semantic_embedding vector(768),
    semantic_model     VARCHAR(120),
    lexical_embedding  vector(768) NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (document_id, chunk_index)
);
CREATE INDEX ix_knowledge_chunks_semantic ON knowledge_chunks USING hnsw (semantic_embedding vector_cosine_ops);
CREATE INDEX ix_knowledge_chunks_lexical ON knowledge_chunks USING hnsw (lexical_embedding vector_cosine_ops);

CREATE TABLE ticket_embeddings (
    ticket_id          UUID PRIMARY KEY REFERENCES tickets (id) ON DELETE CASCADE,
    semantic_embedding vector(768),
    semantic_model     VARCHAR(120),
    lexical_embedding  vector(768) NOT NULL,
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_ticket_embeddings_semantic ON ticket_embeddings USING hnsw (semantic_embedding vector_cosine_ops);
CREATE INDEX ix_ticket_embeddings_lexical ON ticket_embeddings USING hnsw (lexical_embedding vector_cosine_ops);

CREATE TABLE retrieval_history (
    id           UUID PRIMARY KEY,
    user_id      UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    question     VARCHAR(2000) NOT NULL,
    answer       TEXT        NOT NULL,
    grounded     BOOLEAN     NOT NULL,
    top_score    DOUBLE PRECISION,
    sources      JSONB       NOT NULL DEFAULT '[]',
    provider     VARCHAR(60),
    search_mode  VARCHAR(20) NOT NULL,
    latency_ms   BIGINT      NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL,
    updated_at   TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_retrieval_history_user ON retrieval_history (user_id, created_at DESC);
