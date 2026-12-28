-- Enable pgvector extension for semantic clause alignment
CREATE EXTENSION IF NOT EXISTS vector;

-- Application users (email/password + JWT auth)
CREATE TABLE users (
    id            UUID PRIMARY KEY,
    email         VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    display_name  VARCHAR(120) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- Logical contract / agreement container owned by a user
CREATE TABLE agreements (
    id         UUID PRIMARY KEY,
    owner_id   UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    title      VARCHAR(255) NOT NULL,
    doc_type   VARCHAR(50)  NOT NULL DEFAULT 'OTHER',
    created_at TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_agreements_owner_id ON agreements (owner_id);

-- Uploaded version of an agreement (v1, v2, v3...)
CREATE TABLE document_versions (
    id                UUID PRIMARY KEY,
    agreement_id      UUID         NOT NULL REFERENCES agreements (id) ON DELETE CASCADE,
    version_number    INT          NOT NULL,
    filename          VARCHAR(255) NOT NULL,
    storage_key       VARCHAR(255) NOT NULL,
    mime_type         VARCHAR(100),
    content_hash      VARCHAR(64)  NOT NULL,
    file_size_bytes   BIGINT       NOT NULL DEFAULT 0,
    page_count        INT,
    extraction_status VARCHAR(30)  NOT NULL, -- PENDING, EXTRACTED, NEEDS_OCR, FAILED
    error_message     TEXT,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    UNIQUE (agreement_id, version_number)
);
CREATE INDEX idx_document_versions_agreement_id ON document_versions (agreement_id);

-- Segmented clauses for a document version
CREATE TABLE clauses (
    id              UUID PRIMARY KEY,
    version_id      UUID        NOT NULL REFERENCES document_versions (id) ON DELETE CASCADE,
    order_index     INT         NOT NULL,
    section_ref     VARCHAR(100),
    heading         VARCHAR(255),
    page_start      INT,
    page_end        INT,
    raw_text        TEXT        NOT NULL,
    normalized_hash VARCHAR(64) NOT NULL,
    UNIQUE (version_id, order_index)
);
CREATE INDEX idx_clauses_version_id ON clauses (version_id);
CREATE INDEX idx_clauses_normalized_hash ON clauses (version_id, normalized_hash);

-- Provider/model-scoped embeddings (fixed 768 dims across Ollama/Gemini/OpenAI)
CREATE TABLE clause_embeddings (
    clause_id  UUID         NOT NULL REFERENCES clauses (id) ON DELETE CASCADE,
    model_id   VARCHAR(150) NOT NULL,
    dimension  INT          NOT NULL CHECK (dimension = 768),
    embedding  vector(768)  NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    PRIMARY KEY (clause_id, model_id)
);
CREATE INDEX idx_clause_embeddings_hnsw ON clause_embeddings USING hnsw (embedding vector_cosine_ops);

-- Async comparison job between two versions
CREATE TABLE comparison_runs (
    id                UUID PRIMARY KEY,
    agreement_id      UUID        NOT NULL REFERENCES agreements (id) ON DELETE CASCADE,
    created_by        UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    base_version_id   UUID        NOT NULL REFERENCES document_versions (id) ON DELETE CASCADE,
    target_version_id UUID        NOT NULL REFERENCES document_versions (id) ON DELETE CASCADE,
    status            VARCHAR(30) NOT NULL, -- QUEUED, EMBEDDING, MATCHING, ANALYZING, COMPLETED, FAILED
    progress_pct      INT         NOT NULL DEFAULT 0,
    overall_risk      VARCHAR(20),          -- LOW, MEDIUM, HIGH, CRITICAL
    summary           TEXT,
    error_message     TEXT,
    ai_provider       VARCHAR(40),
    ai_model          VARCHAR(120),
    embedding_model   VARCHAR(150),
    stats_json        JSONB,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at      TIMESTAMPTZ
);
CREATE INDEX idx_comparison_runs_created_by ON comparison_runs (created_by, created_at DESC);
CREATE INDEX idx_comparison_runs_agreement_id ON comparison_runs (agreement_id);

-- Individual grounded diff records
CREATE TABLE clause_diffs (
    id                  UUID PRIMARY KEY,
    run_id              UUID             NOT NULL REFERENCES comparison_runs (id) ON DELETE CASCADE,
    base_clause_id      UUID REFERENCES clauses (id) ON DELETE SET NULL,
    target_clause_id    UUID REFERENCES clauses (id) ON DELETE SET NULL,
    change_type         VARCHAR(20)      NOT NULL, -- MODIFIED, ADDED, REMOVED
    similarity_score    DOUBLE PRECISION,
    is_cosmetic         BOOLEAN          NOT NULL DEFAULT FALSE,
    category            VARCHAR(40),               -- PRICING, AUTO_RENEWAL, LIABILITY, TERMINATION, PRIVACY_DATA, ARBITRATION, SLA_SCOPE, OTHER
    severity            VARCHAR(20),               -- LOW, MEDIUM, HIGH, CRITICAL, UNCLASSIFIED
    favors              VARCHAR(20),               -- PROVIDER, CUSTOMER, NEUTRAL
    plain_summary       TEXT,
    risk_explanation    TEXT,
    numeric_deltas_json JSONB,
    keyword_traps_json  JSONB,
    word_diff_json      JSONB,
    pushback_suggestion TEXT,
    sort_order          INT              NOT NULL DEFAULT 0
);
CREATE INDEX idx_clause_diffs_run_id ON clause_diffs (run_id);
