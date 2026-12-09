-- AdvancedRAGStudio database bootstrap (M1.1-B, HD-04, ARCH-001).
--
-- Run once per database by a database administrator (superuser), connected to the TARGET database.
-- It is the only step that needs administrator privileges, and it creates no application table:
--   * the logical roles rag_schema_owner, rag_migrator, rag_ingest, rag_reader (no passwords here;
--     login passwords are set separately, see database-migrations/bootstrap/10-rag-bootstrap.sh);
--   * the pgvector extension (bootstrap privilege, isolated from the migrator and the services);
--   * ownership of the database and the public schema by rag_schema_owner;
--   * removal of the default PUBLIC privileges (CONNECT, TEMPORARY, schema CREATE/USAGE);
--   * the managed-database identity marker that the migration command line requires.
-- Re-running it is safe: roles are created if missing and their attributes are re-asserted.
-- For explicit adoption of an existing database, it also transfers ownership of the two
-- application tables (a catalog-only change, no data is rewritten); see the adoption runbook.
-- Plain SQL without psql meta-commands, so it runs unchanged through psql or JDBC.

DO $rag_bootstrap$
DECLARE
    r text;
    m record;
BEGIN
    IF NOT (SELECT rolsuper FROM pg_roles WHERE rolname = current_user) THEN
        RAISE EXCEPTION 'rag bootstrap must be run by a database administrator (superuser), not %', current_user;
    END IF;
    IF current_database() IN ('postgres', 'template0', 'template1', 'rag_db') THEN
        RAISE EXCEPTION 'rag bootstrap refuses database "%": use a dedicated, newly created database', current_database();
    END IF;
    IF current_setting('server_version_num')::int < 170000 THEN
        RAISE EXCEPTION 'rag bootstrap requires PostgreSQL 17 or newer, found %', current_setting('server_version');
    END IF;

    -- Logical roles. rag_schema_owner never logs in; the others log in once a password is set.
    FOREACH r IN ARRAY ARRAY['rag_schema_owner', 'rag_migrator', 'rag_ingest', 'rag_reader'] LOOP
        IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = r) THEN
            EXECUTE format('CREATE ROLE %I NOLOGIN', r);
        END IF;
        EXECUTE format('ALTER ROLE %I NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS', r);
    END LOOP;
    ALTER ROLE rag_schema_owner NOLOGIN NOINHERIT;
    ALTER ROLE rag_migrator LOGIN INHERIT;
    ALTER ROLE rag_ingest LOGIN INHERIT;
    ALTER ROLE rag_reader LOGIN INHERIT;

    -- The runtime roles and the schema owner are members of nothing; the migrator is a member of
    -- rag_schema_owner only, without inheritance: it must assume the role explicitly (SET ROLE).
    FOR m IN
        SELECT g.rolname AS grp, u.rolname AS member
        FROM pg_auth_members am
        JOIN pg_roles g ON g.oid = am.roleid
        JOIN pg_roles u ON u.oid = am.member
        WHERE u.rolname IN ('rag_schema_owner', 'rag_ingest', 'rag_reader')
           OR (u.rolname = 'rag_migrator' AND g.rolname <> 'rag_schema_owner')
    LOOP
        EXECUTE format('REVOKE %I FROM %I', m.grp, m.member);
    END LOOP;
    -- Dynamic so that the version check above, not a parse error, refuses servers before PostgreSQL 16.
    EXECUTE 'GRANT rag_schema_owner TO rag_migrator WITH INHERIT FALSE, SET TRUE, ADMIN FALSE';

    -- Database: owned by the schema owner, no default PUBLIC access, explicit CONNECT only.
    EXECUTE format('ALTER DATABASE %I OWNER TO rag_schema_owner', current_database());
    EXECUTE format('REVOKE ALL ON DATABASE %I FROM PUBLIC', current_database());
    EXECUTE format('GRANT CONNECT ON DATABASE %I TO rag_migrator, rag_ingest, rag_reader', current_database());
    EXECUTE format('COMMENT ON DATABASE %I IS %L', current_database(), 'advancedragstudio:managed-database:v1');
END
$rag_bootstrap$;

-- pgvector is a bootstrap prerequisite (it needs superuser), never created by a migration.
CREATE EXTENSION IF NOT EXISTS vector;

DO $rag_bootstrap_extension$
DECLARE
    v text := (SELECT extversion FROM pg_extension WHERE extname = 'vector');
BEGIN
    IF string_to_array(v, '.')::int[] < ARRAY[0, 8, 0] THEN
        RAISE EXCEPTION 'pgvector 0.8.0 or newer is required (HD-01), found %. Upgrade the extension within the same PostgreSQL major first.', v;
    END IF;
END
$rag_bootstrap_extension$;

-- Schema public: owned by the schema owner. The migrator and the runtime roles may only look up
-- objects in it (USAGE); only rag_schema_owner can create objects there.
ALTER SCHEMA public OWNER TO rag_schema_owner;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO rag_migrator, rag_ingest, rag_reader;

-- Explicit adoption of an existing database only: the two application tables must be owned by the
-- schema owner before a baseline (catalog-only change; indexes follow their table).
DO $rag_bootstrap_adoption$
DECLARE
    t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['document_master', 'document_chunks'] LOOP
        IF to_regclass('public.' || t) IS NOT NULL THEN
            EXECUTE format('ALTER TABLE public.%I OWNER TO rag_schema_owner', t);
        END IF;
    END LOOP;
END
$rag_bootstrap_adoption$;
