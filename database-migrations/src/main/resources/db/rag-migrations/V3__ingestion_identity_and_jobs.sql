-- V3 - document identity, staged ingestion and ingestion job records (Batch 2B, M1.2: DEF-008, DEF-009,
-- DEF-010, DEF-012; HD-05).
--
-- Additive, transactional (all or nothing). Existing documents, chunks, identities and vectors are not
-- changed: no row is rewritten, nothing is re-embedded and no legacy content hash is computed (HD-05: no
-- backfill).
--
-- document_master
--   * content_hash: SHA-256 (lower-case hex) of the canonical extracted text. NULL for every document
--     that existed before V3 and stays NULL; such rows take no part in duplicate detection.
--   * status: PENDING while an ingestion is still writing chunks, READY once it has completed. Existing
--     rows (and rows inserted without a status) are READY, so they stay visible exactly as before.
--     Retrieval only returns chunks of READY documents; a partially ingested document is never READY.
--   * document_master_content_hash_key: identical content is one document. The unique partial index
--     makes the duplicate decision safe under concurrent ingestion (the loser of a race gets a unique
--     violation instead of a second copy).
--   * document_master_filename_key (UNIQUE(filename), V1) is dropped: under HD-05 changed content with
--     a reused filename is a separate document record, not an overwrite and not a rejection. The V1.1
--     index document_master_filename_idx keeps filename lookups indexed.
--   * document_master_ready_has_chunks: a READY document written by the ingestion service (it always has
--     a content hash) has at least one chunk (DEF-009). Rows without a hash (every pre-existing row, for
--     example zero-chunk documents recorded by the old ingestion, and rows inserted directly) are not
--     constrained and are preserved unchanged.
--
-- ingestion_job: one row per ingestion attempt of an input file: status, failure class, retryability,
--   attempt number and correlation id. Job rows are an audit trail: the ingestion role may insert and
--   update them but not delete them; the retrieval role cannot read them.
--
-- Rollback: there is no automatic down migration. The manual procedure, its preconditions and its data
-- limits are in docs/database/RECOVERY_RUNBOOK.md (section "V3"). Restoring UNIQUE(filename) is only
-- possible while no filename occurs twice.

ALTER TABLE document_master
    ADD COLUMN content_hash VARCHAR(64),
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'READY';

ALTER TABLE document_master
    ADD CONSTRAINT document_master_status_check CHECK (status IN ('PENDING', 'READY')),
    ADD CONSTRAINT document_master_content_hash_check CHECK (content_hash ~ '^[0-9a-f]{64}$');

ALTER TABLE document_master
    ADD CONSTRAINT document_master_ready_has_chunks
        CHECK (status <> 'READY' OR content_hash IS NULL OR total_chunks > 0);

ALTER TABLE document_master DROP CONSTRAINT document_master_filename_key;

CREATE UNIQUE INDEX document_master_content_hash_key ON document_master (content_hash)
    WHERE content_hash IS NOT NULL;

CREATE TABLE ingestion_job (
    id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
    correlation_id VARCHAR(64) NOT NULL,
    filename VARCHAR(500) NOT NULL,
    file_type VARCHAR(10) NOT NULL,
    content_hash VARCHAR(64),
    document_id TEXT,
    status VARCHAR(20) NOT NULL,
    failure_class VARCHAR(40),
    retryable BOOLEAN,
    failure_message VARCHAR(500),
    attempt INTEGER NOT NULL DEFAULT 1,
    chunk_count INTEGER,
    started_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at TIMESTAMPTZ,
    CONSTRAINT ingestion_job_status_check
        CHECK (status IN ('RUNNING', 'SUCCEEDED', 'SKIPPED_DUPLICATE', 'FAILED')),
    CONSTRAINT ingestion_job_failure_check
        CHECK ((status = 'FAILED') = (failure_class IS NOT NULL AND retryable IS NOT NULL)),
    CONSTRAINT ingestion_job_finished_check CHECK ((status = 'RUNNING') = (finished_at IS NULL)),
    CONSTRAINT ingestion_job_attempt_check CHECK (attempt >= 1),
    CONSTRAINT ingestion_job_content_hash_check CHECK (content_hash ~ '^[0-9a-f]{64}$')
);

CREATE INDEX ingestion_job_content_hash_idx ON ingestion_job (content_hash);
CREATE INDEX ingestion_job_filename_idx ON ingestion_job (filename);

REVOKE ALL ON TABLE ingestion_job FROM PUBLIC;
GRANT SELECT, INSERT, UPDATE ON TABLE ingestion_job TO rag_ingest;
