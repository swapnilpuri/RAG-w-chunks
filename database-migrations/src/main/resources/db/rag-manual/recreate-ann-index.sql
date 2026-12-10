-- MANUAL re-creation of the V2 ANN index after a manual rollback (M1.1-D).
--
-- Run only by an operator, as rag_migrator with psql (autocommit), when the history records V2 as
-- applied but the index is absent (validate reports INDEX_MISSING). Identical to V2. If an INVALID
-- index of this name exists (interrupted build), do not use this script: follow the recovery runbook.
-- Afterwards verify: indisvalid and indisready are true and 'validate' conforms.

SET ROLE rag_schema_owner;
CREATE INDEX CONCURRENTLY document_chunks_embedding_halfvec_cosine_idx
    ON public.document_chunks
    USING hnsw ((embedding::halfvec(3072)) halfvec_cosine_ops)
    WITH (m = 16, ef_construction = 64);
RESET ROLE;
