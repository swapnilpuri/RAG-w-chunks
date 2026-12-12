-- V4 (M3.1; ADR-0005, ADR-0006, ADR-0009): versioned configuration registry, chunk provenance
-- (embedding profile key, source offsets), execution traces and the durable usage ledger.
--
-- Additive only. Existing rows keep their content; chunks that already have an embedding are labelled with
-- the registered legacy embedding profile (a provenance label, FR-EMB-004), and their source offsets stay
-- NULL until a reprocess (M6.1). Rollback: db/rag-manual/rollback-v4.sql.

DO $v4_prerequisites$
BEGIN
    IF current_user <> 'rag_schema_owner' THEN
        RAISE EXCEPTION 'V4 must run as rag_schema_owner, not %: use the database-migrations command line', current_user;
    END IF;
    IF to_regclass('public.ingestion_job') IS NULL THEN
        RAISE EXCEPTION 'V4 prerequisite: V3 (ingestion_job) is not applied';
    END IF;
END
$v4_prerequisites$;

-- ---------------------------------------------------------------- configuration registry (ADR-0005)
-- One immutable row per configuration version. The id is <kind>:<name>:<first 16 hex of sha256(body)>,
-- and the database itself checks that the stored body hashes to the id, so a row cannot be altered
-- without breaking its identity. Runtime roles get SELECT and INSERT only.
-- content_key is the same 64-bit hash prefix as a BIGINT (also checked against the body). Chunks reference
-- a profile by this key rather than by the text id: 8 bytes per chunk instead of about 47 keeps the chunk
-- heap narrow, which matters for the HNSW cost estimate (pgvector compares the index pages it expects to
-- read with the heap's pages; RetrievalBenchmarkIT asserts the resulting stage-1 plans).
CREATE TABLE rag_config_version (
    id          VARCHAR(100) PRIMARY KEY,
    kind        VARCHAR(20)  NOT NULL,
    name        VARCHAR(63)  NOT NULL,
    body        TEXT         NOT NULL,
    body_sha256 VARCHAR(64)  NOT NULL,
    content_key BIGINT       NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT rag_config_version_kind_check CHECK (kind IN ('EMBEDDING', 'MODEL', 'PROMPT', 'STRATEGY', 'PRICE')),
    CONSTRAINT rag_config_version_name_check CHECK (name ~ '^[a-z0-9][a-z0-9-]{0,62}$'),
    CONSTRAINT rag_config_version_sha_check CHECK (body_sha256 = encode(sha256(convert_to(body, 'UTF8')), 'hex')),
    CONSTRAINT rag_config_version_id_check
        CHECK (id = lower(kind) || ':' || name || ':' || left(body_sha256, 16)),
    CONSTRAINT rag_config_version_content_key_check
        CHECK (content_key = ('x' || left(body_sha256, 16))::bit(64)::bigint),
    CONSTRAINT rag_config_version_content_key_key UNIQUE (content_key)
);
CREATE INDEX rag_config_version_kind_name_idx ON rag_config_version (kind, name, created_at);

-- The provenance label of every embedding stored before V4 (their model and task type were not recorded).
INSERT INTO rag_config_version (id, kind, name, body, body_sha256, content_key)
SELECT 'embedding:legacy-unversioned:' || left(s.sha, 16), 'EMBEDDING', 'legacy-unversioned', s.body, s.sha,
       ('x' || left(s.sha, 16))::bit(64)::bigint
  FROM (SELECT b.body, encode(sha256(convert_to(b.body, 'UTF8')), 'hex') AS sha
          FROM (SELECT '{"dimensions":3072,"model":"unrecorded","note":"embeddings stored before migration V4","provider":"unrecorded"}'::text AS body) b) s;

-- ---------------------------------------------------------------- chunk provenance (FR-EMB-004, FR-CHK-014)
ALTER TABLE document_chunks
    ADD COLUMN embedding_profile_key BIGINT,
    ADD COLUMN source_start BIGINT,
    ADD COLUMN source_end BIGINT;

UPDATE document_chunks
   SET embedding_profile_key = (SELECT content_key FROM rag_config_version WHERE name = 'legacy-unversioned' AND kind = 'EMBEDDING')
 WHERE embedding IS NOT NULL;

ALTER TABLE document_chunks
    ADD CONSTRAINT document_chunks_embedding_profile_fkey
        FOREIGN KEY (embedding_profile_key) REFERENCES rag_config_version (content_key),
    ADD CONSTRAINT document_chunks_embedding_profile_check
        CHECK (embedding IS NULL OR embedding_profile_key IS NOT NULL),
    -- Both bounds or neither; written so that it never evaluates to NULL (a NULL CHECK would pass).
    ADD CONSTRAINT document_chunks_source_span_check
        CHECK ((source_start IS NULL) = (source_end IS NULL)
               AND (source_start IS NULL OR (source_start >= 0 AND source_end > source_start)));

-- ---------------------------------------------------------------- execution traces (ADR-0006)
CREATE TABLE rag_trace (
    trace_id             VARCHAR(32)  PRIMARY KEY,
    correlation_id       VARCHAR(64),
    subject              VARCHAR(200) NOT NULL,
    endpoint             VARCHAR(40)  NOT NULL,
    strategy_config_id   VARCHAR(100),
    embedding_profile_id VARCHAR(100),
    model_config_id      VARCHAR(100),
    prompt_version_id    VARCHAR(100),
    status               VARCHAR(30)  NOT NULL,
    error_code           VARCHAR(40),
    capture              VARCHAR(10)  NOT NULL,
    started_at           TIMESTAMPTZ  NOT NULL,
    duration_ms          INTEGER      NOT NULL,
    input_tokens         INTEGER,
    output_tokens        INTEGER,
    cost                 NUMERIC(14, 6),
    price_version        VARCHAR(100),
    request              JSONB        NOT NULL,
    response             JSONB        NOT NULL,
    CONSTRAINT rag_trace_trace_id_check CHECK (trace_id ~ '^[0-9a-f]{32}$'),
    CONSTRAINT rag_trace_capture_check CHECK (capture IN ('NONE', 'REDACTED', 'FULL')),
    CONSTRAINT rag_trace_duration_check CHECK (duration_ms >= 0)
);
CREATE INDEX rag_trace_started_at_idx ON rag_trace (started_at);
CREATE INDEX rag_trace_subject_idx ON rag_trace (subject, started_at);

CREATE TABLE rag_trace_step (
    trace_id          VARCHAR(32) NOT NULL,
    step_index        SMALLINT    NOT NULL,
    name              VARCHAR(40) NOT NULL,
    started_offset_ms INTEGER     NOT NULL,
    duration_ms       INTEGER     NOT NULL,
    detail            JSONB       NOT NULL,
    CONSTRAINT rag_trace_step_pkey PRIMARY KEY (trace_id, step_index),
    CONSTRAINT rag_trace_step_trace_fkey FOREIGN KEY (trace_id) REFERENCES rag_trace (trace_id) ON DELETE CASCADE,
    CONSTRAINT rag_trace_step_timing_check CHECK (started_offset_ms >= 0 AND duration_ms >= 0)
);

-- Retention purge (NFR-PRV-003): the runtime role has no DELETE on the trace tables; it may only call this
-- definer function, which deletes traces older than the given retention (never less than one hour).
CREATE FUNCTION rag_purge_traces(retention INTERVAL) RETURNS INTEGER
    LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, public
AS $$
    WITH deleted AS (
        DELETE FROM public.rag_trace
         WHERE started_at < CURRENT_TIMESTAMP - GREATEST(retention, INTERVAL '1 hour')
        RETURNING 1)
    SELECT count(*)::integer FROM deleted
$$;

-- ---------------------------------------------------------------- usage ledger and budgets (ADR-0009)
-- Append-only. A call first inserts a RESERVED row with its estimate; when the actual usage is known an
-- ADJUSTMENT row carries the difference (which may be negative). Budgets sum the rows of a UTC day.
CREATE TABLE rag_usage_ledger (
    id              TEXT         PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    usage_day       DATE         NOT NULL,
    subject         VARCHAR(200) NOT NULL,
    trace_id        VARCHAR(32),
    model_config_id VARCHAR(100) NOT NULL,
    call_kind       VARCHAR(20)  NOT NULL,
    entry           VARCHAR(20)  NOT NULL,
    input_tokens    INTEGER      NOT NULL,
    output_tokens   INTEGER      NOT NULL,
    cost            NUMERIC(14, 6) NOT NULL,
    price_version   VARCHAR(100) NOT NULL,
    CONSTRAINT rag_usage_ledger_call_kind_check CHECK (call_kind IN ('EMBEDDING', 'GENERATION')),
    CONSTRAINT rag_usage_ledger_entry_check CHECK (entry IN ('RESERVED', 'ADJUSTMENT')),
    CONSTRAINT rag_usage_ledger_amounts_check
        CHECK (entry = 'ADJUSTMENT' OR (input_tokens >= 0 AND output_tokens >= 0 AND cost >= 0))
);
CREATE INDEX rag_usage_ledger_day_subject_idx ON rag_usage_ledger (usage_day, subject);

-- ---------------------------------------------------------------- privileges
REVOKE ALL ON TABLE rag_config_version, rag_trace, rag_trace_step, rag_usage_ledger FROM PUBLIC;
REVOKE ALL ON FUNCTION rag_purge_traces(INTERVAL) FROM PUBLIC;
-- Registry: both services register their effective configurations (immutable rows).
GRANT SELECT, INSERT ON TABLE rag_config_version TO rag_reader, rag_ingest;
-- Traces and usage: written by the query service only, append-only.
GRANT SELECT, INSERT ON TABLE rag_trace, rag_trace_step, rag_usage_ledger TO rag_reader;
GRANT EXECUTE ON FUNCTION rag_purge_traces(INTERVAL) TO rag_reader;
-- The ingestion service writes the new chunk columns through its existing UPDATE/INSERT grant on document_chunks.
