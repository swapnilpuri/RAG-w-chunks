-- V2 - approximate-nearest-neighbour index (M1.1-B, HD-01, DEF-002).
--
-- HNSW over a half-precision EXPRESSION of the stored full-precision embedding, cosine distance.
-- The column stays `vector(3072)`: no table rewrite, no dimension reduction, no change to stored
-- vectors, no re-embedding. Retrieval uses this index only for candidate selection and reranks the
-- candidates exactly on the full-precision column (M1.1-C).
-- The query expression must match the index exactly:
--     ORDER BY embedding::halfvec(3072) <=> CAST(:query AS halfvec(3072))
--
-- Non-transactional (V2__halfvec_hnsw_cosine_index.sql.conf: executeInTransaction=false), because
-- CREATE INDEX CONCURRENTLY cannot run in a transaction block. The command line runs Flyway with
-- session-level advisory locks (flyway.postgresql.transactional.lock=false), so its own lock cannot
-- hold an open transaction that the concurrent build would wait for.
--
-- If this migration is interrupted, PostgreSQL may leave an INVALID index behind and Flyway records V2
-- as failed. Do not repair blindly: follow docs/database/RECOVERY_RUNBOOK.md (inspect pg_index,
-- drop only the positively identified invalid index CONCURRENTLY, then repair and migrate again).
-- Resources: a 3072-dimensional halfvec HNSW index needs about 6 KiB per row plus graph links; build
-- time and memory grow with the row count (see the runbook for maintenance_work_mem guidance).

DO $v2_prerequisites$
DECLARE
    v text := (SELECT extversion FROM pg_extension WHERE extname = 'vector');
    leftover record;
BEGIN
    IF v IS NULL OR string_to_array(v, '.')::int[] < ARRAY[0, 8, 0] THEN
        RAISE EXCEPTION 'V2 prerequisite: pgvector 0.8.0 or newer is required for halfvec HNSW, found %', coalesce(v, 'none');
    END IF;
    SELECT i.indisvalid, i.indisready, pg_get_indexdef(c.oid) AS definition
      INTO leftover
      FROM pg_class c
      LEFT JOIN pg_index i ON i.indexrelid = c.oid
     WHERE c.relnamespace = 'public'::regnamespace
       AND c.relname = 'document_chunks_embedding_halfvec_cosine_idx';
    IF FOUND THEN
        RAISE EXCEPTION 'V2: relation document_chunks_embedding_halfvec_cosine_idx already exists (valid %, ready %, definition: %). It may be left over from an interrupted concurrent build. Follow docs/database/RECOVERY_RUNBOOK.md; nothing was changed.',
            leftover.indisvalid, leftover.indisready, leftover.definition;
    END IF;
END
$v2_prerequisites$;

CREATE INDEX CONCURRENTLY document_chunks_embedding_halfvec_cosine_idx
    ON document_chunks
    USING hnsw ((embedding::halfvec(3072)) halfvec_cosine_ops)
    WITH (m = 16, ef_construction = 64);
