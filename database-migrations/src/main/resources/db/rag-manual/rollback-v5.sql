-- Manual rollback of V5 (knowledge-base scope and access, M3.2). NOT a Flyway migration and never run
-- automatically. Procedure, preconditions and data limits: docs/database/RECOVERY_RUNBOOK.md (§6.1 "V4 and V5").
--
-- Run as rag_schema_owner (for example: connect as rag_migrator, then SET ROLE rag_schema_owner), with both
-- services stopped, after a verified backup and after deploying a build without V5. One transaction: it
-- either completes or changes nothing.
--
-- Data that is lost: knowledge-base grants, role assignments (only the bootstrap administrators remain) and
-- every audit_event row (export it first: it is the administrative audit trail). Documents and chunks are kept.
-- Refused (nothing changed) when removing V5 would widen access:
--   * a document belongs to a knowledge base other than kb-default (its scope would be lost), or
--   * a document has a document-level ACL (the document would become visible to every reader).

BEGIN;

DO $rollback_v5$
DECLARE
    scoped bigint;
    restricted bigint;
BEGIN
    IF current_user <> 'rag_schema_owner' THEN
        RAISE EXCEPTION 'rollback-v5 must run as rag_schema_owner, not %', current_user;
    END IF;
    SELECT count(*) INTO scoped FROM document_master WHERE kb_id <> 'kb-default';
    IF scoped > 0 THEN
        RAISE EXCEPTION 'rollback-v5 refused: % document(s) belong to a knowledge base other than kb-default; nothing was changed', scoped;
    END IF;
    SELECT count(DISTINCT document_id) INTO restricted FROM document_acl;
    IF restricted > 0 THEN
        RAISE EXCEPTION 'rollback-v5 refused: % document(s) have a document ACL and would become visible to every reader; nothing was changed', restricted;
    END IF;
END
$rollback_v5$;

DROP TABLE audit_event;
DROP TABLE rag_principal_role;
DROP TABLE document_acl;
DROP TABLE kb_grant;
DROP INDEX document_chunks_kb_idx;
ALTER TABLE document_chunks
    DROP CONSTRAINT document_chunks_document_kb_fkey,
    DROP COLUMN kb_id;
DROP INDEX document_master_kb_idx;
ALTER TABLE document_master
    DROP CONSTRAINT document_master_id_kb_key,
    DROP CONSTRAINT document_master_kb_fkey,
    DROP COLUMN kb_id;
DROP TABLE knowledge_base;
DELETE FROM flyway_schema_history WHERE version = '5';

COMMIT;
