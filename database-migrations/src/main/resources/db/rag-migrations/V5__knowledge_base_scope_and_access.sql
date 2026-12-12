-- V5 (M3.2; ADR-0007): knowledge-base scope on every content row, KB grants, document ACLs, role
-- assignments and the append-only audit log.
--
-- Every existing document and chunk is assigned to the open default knowledge base 'kb-default' in this
-- transaction (AC-M3.2-03). The assignment is verified before commit: row counts and a content checksum
-- over every document and chunk must be identical before and after, otherwise the migration fails and
-- nothing changes. Rollback: db/rag-manual/rollback-v5.sql.

DO $v5_prerequisites$
BEGIN
    IF current_user <> 'rag_schema_owner' THEN
        RAISE EXCEPTION 'V5 must run as rag_schema_owner, not %: use the database-migrations command line', current_user;
    END IF;
    IF to_regclass('public.rag_config_version') IS NULL THEN
        RAISE EXCEPTION 'V5 prerequisite: V4 (rag_config_version) is not applied';
    END IF;
END
$v5_prerequisites$;

-- Content fingerprint before the change (documents and chunks, including embeddings).
CREATE TEMPORARY TABLE v5_fingerprint ON COMMIT DROP AS
SELECT (SELECT count(*) FROM document_master) AS documents,
       (SELECT count(*) FROM document_chunks) AS chunks,
       (SELECT coalesce(md5(string_agg(md5(concat_ws('|', id, filename, file_type, total_chunks, metadata::text,
                                                     content_hash, status)), '' ORDER BY id COLLATE "C")), '')
          FROM document_master) AS document_digest,
       (SELECT coalesce(md5(string_agg(md5(concat_ws('|', id, document_id, chunk_index, content, embedding::text,
                                                     token_count, metadata::text)), '' ORDER BY id COLLATE "C")), '')
          FROM document_chunks) AS chunk_digest;

CREATE TABLE knowledge_base (
    id         VARCHAR(64)  PRIMARY KEY,
    name       VARCHAR(200) NOT NULL,
    visibility VARCHAR(12)  NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by VARCHAR(200) NOT NULL,
    CONSTRAINT knowledge_base_id_check CHECK (id ~ '^kb-[a-z0-9][a-z0-9-]{0,60}$'),
    CONSTRAINT knowledge_base_visibility_check CHECK (visibility IN ('OPEN', 'RESTRICTED'))
);
INSERT INTO knowledge_base (id, name, visibility, created_by)
VALUES ('kb-default', 'Default knowledge base', 'OPEN', 'migration:V5');

-- A constant default is a catalog-only change in PostgreSQL 11+: no row is rewritten.
ALTER TABLE document_master
    ADD COLUMN kb_id VARCHAR(64) NOT NULL DEFAULT 'kb-default';
ALTER TABLE document_master
    ADD CONSTRAINT document_master_kb_fkey FOREIGN KEY (kb_id) REFERENCES knowledge_base (id),
    ADD CONSTRAINT document_master_id_kb_key UNIQUE (id, kb_id);

ALTER TABLE document_chunks
    ADD COLUMN kb_id VARCHAR(64) NOT NULL DEFAULT 'kb-default';
-- A chunk is always in its document's knowledge base (composite key), so a scope filter on chunks is
-- exactly a scope filter on documents.
ALTER TABLE document_chunks
    ADD CONSTRAINT document_chunks_document_kb_fkey FOREIGN KEY (document_id, kb_id)
        REFERENCES document_master (id, kb_id) ON DELETE CASCADE ON UPDATE CASCADE;
CREATE INDEX document_chunks_kb_idx ON document_chunks (kb_id);
CREATE INDEX document_master_kb_idx ON document_master (kb_id);

-- Subjects: 'apikey:key-<8 hex>' (API-key fingerprint), 'oidc:<sub>' (after DR-G2-HD11B) or 'anonymous'
-- (loopback-only dev profile).
CREATE TABLE kb_grant (
    kb_id      VARCHAR(64)  NOT NULL,
    subject    VARCHAR(200) NOT NULL,
    permission VARCHAR(10)  NOT NULL,
    granted_at TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    granted_by VARCHAR(200) NOT NULL,
    CONSTRAINT kb_grant_pkey PRIMARY KEY (kb_id, subject, permission),
    CONSTRAINT kb_grant_kb_fkey FOREIGN KEY (kb_id) REFERENCES knowledge_base (id) ON DELETE CASCADE,
    CONSTRAINT kb_grant_subject_check CHECK (subject ~ '^(apikey:key-[0-9a-f]{8}|oidc:[A-Za-z0-9._@:-]{1,180}|anonymous)$'),
    CONSTRAINT kb_grant_permission_check CHECK (permission IN ('READ', 'WRITE'))
);

-- A document with at least one row is visible only to the listed subjects (who also need KB access).
CREATE TABLE document_acl (
    document_id TEXT         NOT NULL,
    subject     VARCHAR(200) NOT NULL,
    granted_at  TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    granted_by  VARCHAR(200) NOT NULL,
    CONSTRAINT document_acl_pkey PRIMARY KEY (document_id, subject),
    CONSTRAINT document_acl_document_fkey FOREIGN KEY (document_id) REFERENCES document_master (id) ON DELETE CASCADE,
    CONSTRAINT document_acl_subject_check CHECK (subject ~ '^(apikey:key-[0-9a-f]{8}|oidc:[A-Za-z0-9._@:-]{1,180}|anonymous|nobody)$')
);

CREATE TABLE rag_principal_role (
    subject    VARCHAR(200) NOT NULL,
    role       VARCHAR(20)  NOT NULL,
    granted_at TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    granted_by VARCHAR(200) NOT NULL,
    CONSTRAINT rag_principal_role_pkey PRIMARY KEY (subject, role),
    CONSTRAINT rag_principal_role_subject_check CHECK (subject ~ '^(apikey:key-[0-9a-f]{8}|oidc:[A-Za-z0-9._@:-]{1,180}|anonymous)$'),
    CONSTRAINT rag_principal_role_role_check CHECK (role IN ('READER', 'KB_EDITOR', 'EVALUATOR', 'ADMIN'))
);

CREATE TABLE audit_event (
    id             TEXT         PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
    occurred_at    TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    subject        VARCHAR(200) NOT NULL,
    action         VARCHAR(60)  NOT NULL,
    target         VARCHAR(300),
    outcome        VARCHAR(20)  NOT NULL,
    correlation_id VARCHAR(64),
    trace_id       VARCHAR(32),
    details        JSONB        NOT NULL DEFAULT '{}'::jsonb,
    CONSTRAINT audit_event_outcome_check CHECK (outcome IN ('SUCCEEDED', 'DENIED', 'FAILED'))
);
CREATE INDEX audit_event_occurred_at_idx ON audit_event (occurred_at);

-- ---------------------------------------------------------------- privileges
REVOKE ALL ON TABLE knowledge_base, kb_grant, document_acl, rag_principal_role, audit_event FROM PUBLIC;
GRANT SELECT ON TABLE knowledge_base TO rag_reader, rag_ingest;
-- The query service enforces scope (reads grants, ACLs and roles) and serves the admin API (inserts and
-- deletes grants, ACL entries and role assignments). The audit log is append-only.
GRANT SELECT, INSERT, DELETE ON TABLE kb_grant, document_acl, rag_principal_role TO rag_reader;
GRANT SELECT, INSERT ON TABLE audit_event TO rag_reader;

-- ---------------------------------------------------------------- lossless assignment check (AC-M3.2-03)
DO $v5_verify$
DECLARE
    before RECORD;
    after RECORD;
    unassigned BIGINT;
BEGIN
    SELECT * INTO before FROM v5_fingerprint;
    SELECT (SELECT count(*) FROM document_master) AS documents,
           (SELECT count(*) FROM document_chunks) AS chunks,
           (SELECT coalesce(md5(string_agg(md5(concat_ws('|', id, filename, file_type, total_chunks, metadata::text,
                                                         content_hash, status)), '' ORDER BY id COLLATE "C")), '')
              FROM document_master) AS document_digest,
           (SELECT coalesce(md5(string_agg(md5(concat_ws('|', id, document_id, chunk_index, content, embedding::text,
                                                         token_count, metadata::text)), '' ORDER BY id COLLATE "C")), '')
              FROM document_chunks) AS chunk_digest
      INTO after;
    IF before.documents <> after.documents OR before.chunks <> after.chunks
       OR before.document_digest <> after.document_digest OR before.chunk_digest <> after.chunk_digest THEN
        RAISE EXCEPTION 'V5 default knowledge-base assignment changed content: before %/% after %/%',
            before.documents, before.chunks, after.documents, after.chunks;
    END IF;
    SELECT (SELECT count(*) FROM document_master WHERE kb_id <> 'kb-default')
         + (SELECT count(*) FROM document_chunks WHERE kb_id <> 'kb-default') INTO unassigned;
    IF unassigned <> 0 THEN
        RAISE EXCEPTION 'V5: % existing rows are not in kb-default', unassigned;
    END IF;
    RAISE NOTICE 'V5: % documents and % chunks assigned to kb-default without content change',
        after.documents, after.chunks;
END
$v5_verify$;
