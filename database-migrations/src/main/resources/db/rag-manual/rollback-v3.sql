-- Manual rollback of V3 (ingestion identity and job records, Batch 2B). NOT a Flyway migration and never
-- run automatically. Procedure, preconditions and data limits: docs/database/RECOVERY_RUNBOOK.md ("V3").
--
-- Run as rag_schema_owner (for example: connect as rag_migrator, then SET ROLE rag_schema_owner), with both
-- services stopped and after a verified backup. One transaction: it either completes or changes nothing.
--
-- Data that is lost: every ingestion_job row (export it first if the audit trail is needed) and the
-- content hashes and PENDING/READY status of documents. Documents and chunks are kept.
-- Refused (nothing changed) when:
--   * a document is still PENDING (an ingestion is running or was interrupted; let it finish or run the
--     ingestion service's startup recovery first), or
--   * a filename occurs more than once (HD-05 allowed it after V3; UNIQUE(filename) cannot be restored
--     without deleting documents, which this script never does), or
--   * V4 or V5 is still applied (roll them back first: rollback-v5.sql, then rollback-v4.sql).

BEGIN;

DO $rollback_v3$
DECLARE
    pending bigint;
    duplicated bigint;
BEGIN
    IF current_user <> 'rag_schema_owner' THEN
        RAISE EXCEPTION 'rollback-v3 must run as rag_schema_owner, not %', current_user;
    END IF;
    IF EXISTS (SELECT 1 FROM flyway_schema_history WHERE version IN ('4', '5')) THEN
        RAISE EXCEPTION 'rollback-v3 refused: V4 or V5 is still applied (run rollback-v5.sql and rollback-v4.sql first); nothing was changed';
    END IF;
    SELECT count(*) INTO pending FROM document_master WHERE status <> 'READY';
    IF pending > 0 THEN
        RAISE EXCEPTION 'rollback-v3 refused: % document(s) are not READY; nothing was changed', pending;
    END IF;
    SELECT count(*) INTO duplicated FROM (SELECT filename FROM document_master GROUP BY filename HAVING count(*) > 1) d;
    IF duplicated > 0 THEN
        RAISE EXCEPTION 'rollback-v3 refused: % filename(s) occur more than once, UNIQUE(filename) cannot be restored; nothing was changed', duplicated;
    END IF;
END
$rollback_v3$;

DROP TABLE ingestion_job;
DROP INDEX document_master_content_hash_key;
ALTER TABLE document_master
    DROP CONSTRAINT document_master_ready_has_chunks,
    DROP CONSTRAINT document_master_content_hash_check,
    DROP CONSTRAINT document_master_status_check,
    DROP COLUMN content_hash,
    DROP COLUMN status;
ALTER TABLE document_master ADD CONSTRAINT document_master_filename_key UNIQUE (filename);
DELETE FROM flyway_schema_history WHERE version = '3';

COMMIT;
