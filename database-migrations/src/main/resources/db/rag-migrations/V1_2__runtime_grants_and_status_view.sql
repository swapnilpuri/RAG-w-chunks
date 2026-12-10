-- V1.2 - runtime role privileges and the read-only migration status view (M1.1-B, HD-04).
--
-- A separate migration (not part of V1) so that an explicitly adopted database, baselined at V1,
-- receives exactly the same runtime privileges as a fresh one.
--   rag_ingest: the application DML the ingestion service needs (it deletes a document and its chunks
--               when ingestion fails).
--   rag_reader: read-only access for the retrieval service.
-- Neither role receives DDL, ownership, TRUNCATE, REFERENCES, TRIGGER or access to the Flyway history
-- table. Both may read rag_schema_migration_status, a view that exposes only what the services need to
-- verify schema readiness at startup (versions, checksums and success flags), not scripts, users or
-- timings. The view runs with its owner's privileges, so no grant on the history table is needed.

REVOKE ALL ON TABLE document_master, document_chunks FROM PUBLIC;
GRANT SELECT, INSERT, UPDATE, DELETE ON TABLE document_master, document_chunks TO rag_ingest;
GRANT SELECT ON TABLE document_master, document_chunks TO rag_reader;

REVOKE ALL ON TABLE flyway_schema_history FROM PUBLIC;

CREATE VIEW rag_schema_migration_status AS
    SELECT installed_rank, version, type, checksum, success
      FROM flyway_schema_history
     WHERE version IS NOT NULL;

REVOKE ALL ON TABLE rag_schema_migration_status FROM PUBLIC;
GRANT SELECT ON TABLE rag_schema_migration_status TO rag_ingest, rag_reader;
