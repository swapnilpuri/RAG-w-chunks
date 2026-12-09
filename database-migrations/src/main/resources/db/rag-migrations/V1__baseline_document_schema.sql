-- V1 - baseline document schema (M1.1-B, HD-04, DEF-002, ARCH-001).
--
-- The two application tables exactly as the legacy document-streaming-ingestion-service/init.sql
-- (43d1e36) defined them: TEXT primary keys with UUID defaults, foreign key with ON DELETE CASCADE,
-- the same unique constraints, columns, types, nullability, timestamps and defaults, and the
-- full-precision `embedding vector(3072)` column.
-- Deliberately NOT included:
--   * the full-precision 3072-dimensional HNSW index (pgvector rejects HNSW/IVFFlat above 2000
--     dimensions on `vector`; DEF-002). The ANN index is the halfvec expression index of V2;
--   * the secondary indexes (V1.1), so that V1.1 can verify and adopt them on existing databases;
--   * CREATE EXTENSION (a bootstrap prerequisite that needs superuser, verified below);
--   * IF NOT EXISTS: an unexpected pre-existing table must fail the migration, never be skipped.
-- Runs as rag_schema_owner (the command line connects as rag_migrator and assumes that role).

DO $v1_prerequisites$
DECLARE
    v text := (SELECT extversion FROM pg_extension WHERE extname = 'vector');
BEGIN
    IF v IS NULL THEN
        RAISE EXCEPTION 'V1 prerequisite: extension "vector" is not installed in database "%". Run the database bootstrap as a database administrator first.', current_database();
    END IF;
    IF string_to_array(v, '.')::int[] < ARRAY[0, 8, 0] THEN
        RAISE EXCEPTION 'V1 prerequisite: pgvector 0.8.0 or newer is required, found %', v;
    END IF;
    IF current_user <> 'rag_schema_owner' THEN
        RAISE EXCEPTION 'V1 must run as rag_schema_owner, not %: use the database-migrations command line', current_user;
    END IF;
    IF NOT has_schema_privilege('public', 'CREATE') THEN
        RAISE EXCEPTION 'V1 prerequisite: rag_schema_owner cannot create objects in schema public. Run the database bootstrap first.';
    END IF;
END
$v1_prerequisites$;

CREATE TABLE document_master (
    id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
    filename VARCHAR(500) NOT NULL,
    file_type VARCHAR(10) NOT NULL,
    total_chunks INTEGER NOT NULL DEFAULT 0,
    metadata JSONB,
    ingested_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(filename)
);

CREATE TABLE document_chunks (
    id TEXT PRIMARY KEY DEFAULT gen_random_uuid()::TEXT,
    document_id TEXT NOT NULL,
    chunk_index INTEGER NOT NULL,
    content TEXT NOT NULL,
    embedding vector(3072),
    token_count INTEGER,
    metadata JSONB,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_document
        FOREIGN KEY(document_id)
        REFERENCES document_master(id)
        ON DELETE CASCADE,
    UNIQUE(document_id, chunk_index)
);
