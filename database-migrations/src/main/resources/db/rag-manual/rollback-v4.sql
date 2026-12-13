-- Manual rollback of V4 (configuration registry, chunk provenance, traces and usage, M2/M3.1). NOT a Flyway
-- migration and never run automatically. Procedure, preconditions and data limits:
-- docs/database/RECOVERY_RUNBOOK.md (§6.1 "V4 and V5").
--
-- Run as rag_schema_owner (for example: connect as rag_migrator, then SET ROLE rag_schema_owner), with both
-- services stopped, after a verified backup and after deploying a build without V4. Run rollback-v5.sql first.
-- One transaction: it either completes or changes nothing.
--
-- Data that is lost: every registered configuration version, chunk provenance (embedding profile and source
-- spans; citations fall back to UNAVAILABLE spans after re-applying V4), all execution traces and the usage
-- ledger (export it first if cost history or budget evidence is needed). Documents, chunks and embeddings are kept.
-- Refused (nothing changed) while V5 is still applied.

BEGIN;

DO $rollback_v4$
BEGIN
    IF current_user <> 'rag_schema_owner' THEN
        RAISE EXCEPTION 'rollback-v4 must run as rag_schema_owner, not %', current_user;
    END IF;
    IF EXISTS (SELECT 1 FROM flyway_schema_history WHERE version = '5') OR to_regclass('public.knowledge_base') IS NOT NULL THEN
        RAISE EXCEPTION 'rollback-v4 refused: V5 is still applied (run rollback-v5.sql first); nothing was changed';
    END IF;
END
$rollback_v4$;

DROP FUNCTION rag_purge_traces(INTERVAL);
DROP TABLE rag_usage_ledger;
DROP TABLE rag_trace_step;
DROP TABLE rag_trace;
ALTER TABLE document_chunks
    DROP CONSTRAINT document_chunks_source_span_check,
    DROP CONSTRAINT document_chunks_embedding_profile_check,
    DROP CONSTRAINT document_chunks_embedding_profile_fkey,
    DROP COLUMN embedding_profile_key,
    DROP COLUMN source_start,
    DROP COLUMN source_end;
DROP TABLE rag_config_version;
DELETE FROM flyway_schema_history WHERE version = '4';

COMMIT;
