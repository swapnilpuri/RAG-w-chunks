-- V1.1 - ordinary relational indexes (M1.1-B, DEF-002, HD-04).
--
-- The two secondary indexes of the legacy init.sql. On a fresh database both are created. On an
-- explicitly adopted database (baselined at V1) an index with the same name may already exist: it is
-- kept only if its full definition is identical and it is valid and ready; any other pre-existing
-- definition fails the migration so that a human can inspect it. Nothing is dropped or replaced.
--
-- Observation (not changed, out of scope): document_master_filename_idx duplicates the btree index
-- that backs the UNIQUE(filename) constraint, and chunks_document_id_idx is a prefix of the
-- UNIQUE(document_id, chunk_index) index. Both are preserved for compatibility.

DO $v1_1$
DECLARE
    spec record;
    existing record;
BEGIN
    FOR spec IN
        SELECT * FROM (VALUES
            ('chunks_document_id_idx',
             'CREATE INDEX chunks_document_id_idx ON public.document_chunks USING btree (document_id)',
             'CREATE INDEX chunks_document_id_idx ON public.document_chunks USING btree (document_id)'),
            ('document_master_filename_idx',
             'CREATE INDEX document_master_filename_idx ON public.document_master USING btree (filename)',
             'CREATE INDEX document_master_filename_idx ON public.document_master USING btree (filename)')
        ) AS s(name, expected_definition, create_statement)
    LOOP
        SELECT c.relkind, i.indisvalid, i.indisready, pg_get_indexdef(c.oid) AS definition
          INTO existing
          FROM pg_class c
          LEFT JOIN pg_index i ON i.indexrelid = c.oid
         WHERE c.relnamespace = 'public'::regnamespace AND c.relname = spec.name;

        IF NOT FOUND THEN
            EXECUTE spec.create_statement;
        ELSIF existing.relkind = 'i'
              AND existing.definition = spec.expected_definition
              AND existing.indisvalid AND existing.indisready THEN
            RAISE NOTICE 'V1.1: keeping existing equivalent index % (definition verified)', spec.name;
        ELSE
            RAISE EXCEPTION 'V1.1: existing relation "%" is not the expected index (kind %, valid %, ready %, definition: %). Inspect it manually; nothing was changed.',
                spec.name, existing.relkind, existing.indisvalid, existing.indisready, existing.definition;
        END IF;
    END LOOP;
END
$v1_1$;
