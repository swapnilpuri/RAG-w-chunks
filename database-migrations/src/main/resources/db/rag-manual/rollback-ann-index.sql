-- MANUAL index rollback (M1.1-D): removes the V2 halfvec HNSW ANN index without touching table data.
--
-- Run only by an operator, deliberately, as rag_migrator with psql (autocommit; DROP INDEX
-- CONCURRENTLY cannot run inside a transaction block). Never automated.
-- Effect: the services keep running; retrieval uses the exact full-precision cosine search path
-- (rag.retrieval.exact-fallback-enabled=true) or refuses, as configured. The migration history keeps
-- V2 as applied, so 'validate' reports INDEX_MISSING until the index is recreated with
-- recreate-ann-index.sql. No document, chunk, metadata or stored vector is changed.
-- Inspect first:
--   SELECT i.indisvalid, i.indisready, pg_get_indexdef(i.indexrelid)
--     FROM pg_index i WHERE i.indexrelid = 'public.document_chunks_embedding_halfvec_cosine_idx'::regclass;

SET ROLE rag_schema_owner;
DROP INDEX CONCURRENTLY IF EXISTS public.document_chunks_embedding_halfvec_cosine_idx;
RESET ROLE;
