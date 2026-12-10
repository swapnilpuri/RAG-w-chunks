package com.rag.learning.db.it;

import com.rag.learning.db.conformance.ConformanceIssue;
import com.rag.learning.db.conformance.RuntimeSchemaVerifier;
import com.rag.learning.db.conformance.RuntimeSchemaVerifier.Access;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres.Server;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * HD-04 runtime role separation, verified by executing statements (negative permission tests), not by
 * reading configuration: the ingestion and retrieval roles get exactly their DML/read access and
 * nothing else (no DDL, no temporary objects, no schema or database creation, no ownership, no role
 * assumption, no access to the migration history), and the startup verifier enforces least privilege.
 */
class RuntimeRolePrivilegeIT {

    private static String db;

    @BeforeAll
    static void migrate() throws Exception {
        db = DisposablePostgres.freshMigratedDatabase("roles");
    }

    @AfterAll
    static void drop() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    private static final List<String> FORBIDDEN_FOR_EVERY_RUNTIME_ROLE = List.of(
            "CREATE TABLE public.rogue (id int)",
            "CREATE TEMPORARY TABLE rogue_tmp (id int)",
            "CREATE SCHEMA rogue",
            "CREATE DATABASE rogue_db",
            "CREATE ROLE rogue_role",
            "CREATE INDEX rogue_idx ON public.document_chunks (chunk_index)",
            "ALTER TABLE public.document_chunks ADD COLUMN rogue int",
            "DROP TABLE public.document_chunks",
            "DROP INDEX public." + SchemaContract.ANN_INDEX,
            "TRUNCATE public.document_chunks",
            "SELECT * FROM public.flyway_schema_history",
            "INSERT INTO public.flyway_schema_history (installed_rank, description, type, script, installed_by, execution_time, success) "
                    + "VALUES (99, 'x', 'SQL', 'x', 'x', 0, true)",
            "DELETE FROM public.flyway_schema_history",
            "SET ROLE rag_schema_owner",
            "SET ROLE rag_migrator",
            "CREATE EXTENSION IF NOT EXISTS pg_trgm",
            "CREATE FUNCTION public.rogue() RETURNS int LANGUAGE sql AS 'SELECT 1'",
            "COPY public.document_master TO PROGRAM 'true'");

    @Test
    void roleAttributesAndMembershipsAreMinimal() throws Exception {
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT rolname, rolsuper, rolcreatedb, rolcreaterole, rolreplication, rolbypassrls, "
                     + "rolcanlogin, (SELECT count(*) FROM pg_auth_members am WHERE am.member = r.oid) "
                     + "FROM pg_roles r WHERE rolname IN ('rag_schema_owner', 'rag_migrator', 'rag_ingest', 'rag_reader') ORDER BY rolname")) {
            List<String> rows = new ArrayList<>();
            while (rs.next()) {
                rows.add(rs.getString(1) + " super=" + rs.getBoolean(2) + " createdb=" + rs.getBoolean(3)
                        + " createrole=" + rs.getBoolean(4) + " repl=" + rs.getBoolean(5) + " bypassrls=" + rs.getBoolean(6)
                        + " login=" + rs.getBoolean(7) + " memberships=" + rs.getInt(8));
            }
            assertThat(rows).containsExactly(
                    "rag_ingest super=false createdb=false createrole=false repl=false bypassrls=false login=true memberships=0",
                    "rag_migrator super=false createdb=false createrole=false repl=false bypassrls=false login=true memberships=1",
                    "rag_reader super=false createdb=false createrole=false repl=false bypassrls=false login=true memberships=0",
                    "rag_schema_owner super=false createdb=false createrole=false repl=false bypassrls=false login=false memberships=0");
        }
    }

    @Test
    void ingestionRoleHasApplicationDmlOnly() throws Exception {
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_INGEST); Statement s = c.createStatement()) {
            s.execute("INSERT INTO document_master (id, filename, file_type) VALUES ('d1', 'a.txt', 'txt')");
            s.execute("INSERT INTO document_chunks (id, document_id, chunk_index, content) VALUES ('c1', 'd1', 0, 'x')");
            s.execute("UPDATE document_master SET total_chunks = 1 WHERE id = 'd1'");
            try (ResultSet rs = s.executeQuery("SELECT count(*) FROM document_chunks")) {
                rs.next();
                assertThat(rs.getInt(1)).isEqualTo(1);
            }
            try (ResultSet rs = s.executeQuery("SELECT count(*) FROM rag_schema_migration_status WHERE success")) {
                rs.next();
                assertThat(rs.getInt(1)).isEqualTo(SchemaContract.migrationManifest().size());
            }
            s.execute("DELETE FROM document_master WHERE id = 'd1'"); // cascades to the chunk
            for (String statement : FORBIDDEN_FOR_EVERY_RUNTIME_ROLE) {
                assertDenied(c, statement);
            }
        }
    }

    @Test
    void retrievalRoleIsReadOnly() throws Exception {
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_READER); Statement s = c.createStatement()) {
            try (ResultSet rs = s.executeQuery("SELECT count(*) FROM document_chunks dc JOIN document_master dm ON dm.id = dc.document_id")) {
                assertThat(rs.next()).isTrue();
            }
            for (String statement : List.of(
                    "INSERT INTO document_master (id, filename, file_type) VALUES ('r1', 'r.txt', 'txt')",
                    "UPDATE document_master SET total_chunks = 2",
                    "DELETE FROM document_chunks")) {
                assertDenied(c, statement);
            }
            for (String statement : FORBIDDEN_FOR_EVERY_RUNTIME_ROLE) {
                assertDenied(c, statement);
            }
        }
    }

    @Test
    void startupVerifierEnforcesLeastPrivilege() throws Exception {
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_READER)) {
            RuntimeSchemaVerifier.Result result = RuntimeSchemaVerifier.verify(c, Access.READ_ONLY);
            assertThat(result.annIndexAvailable()).isTrue();
            assertThat(result.runtimeRole()).isEqualTo(SchemaContract.ROLE_READER);
        }
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_INGEST)) {
            assertThat(RuntimeSchemaVerifier.verify(c, Access.READ_WRITE).annIndexAvailable()).isTrue();
        }
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_INGEST)) {
            assertThatThrownBy(() -> RuntimeSchemaVerifier.verify(c, Access.READ_ONLY))
                    .isInstanceOfSatisfying(RuntimeSchemaVerifier.SchemaNotReadyException.class, e ->
                            assertThat(e.report().has(ConformanceIssue.Code.RUNTIME_ROLE_NOT_LEAST_PRIVILEGE)).isTrue());
        }
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_READER)) {
            assertThatThrownBy(() -> RuntimeSchemaVerifier.verify(c, Access.READ_WRITE))
                    .isInstanceOfSatisfying(RuntimeSchemaVerifier.SchemaNotReadyException.class, e ->
                            assertThat(e.report().has(ConformanceIssue.Code.PRIVILEGE_MISSING)).isTrue());
        }
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_MIGRATOR)) {
            assertThatThrownBy(() -> RuntimeSchemaVerifier.verify(c, Access.READ_ONLY))
                    .isInstanceOfSatisfying(RuntimeSchemaVerifier.SchemaNotReadyException.class, e ->
                            assertThat(e.report().has(ConformanceIssue.Code.RUNTIME_ROLE_NOT_LEAST_PRIVILEGE)).isTrue());
        }
        try (Connection c = DisposablePostgres.admin(Server.PG17, db)) {
            assertThatThrownBy(() -> RuntimeSchemaVerifier.verify(c, Access.READ_ONLY))
                    .isInstanceOfSatisfying(RuntimeSchemaVerifier.SchemaNotReadyException.class, e ->
                            assertThat(e.getMessage()).contains("superuser"));
        }
    }

    @Test
    void publicHasNoDefaultPrivileges() throws Exception {
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT "
                     + "(SELECT count(*) FROM pg_database d, aclexplode(d.datacl) a WHERE d.datname = current_database() AND a.grantee = 0), "
                     + "(SELECT count(*) FROM pg_namespace n, aclexplode(n.nspacl) a WHERE n.nspname = 'public' AND a.grantee = 0), "
                     + "has_database_privilege('rag_reader', current_database(), 'TEMPORARY'), "
                     + "has_database_privilege('rag_ingest', current_database(), 'CREATE'), "
                     + "(SELECT count(*) FROM pg_class c, aclexplode(c.relacl) a WHERE c.relnamespace = 'public'::regnamespace AND a.grantee = 0)")) {
            rs.next();
            assertThat(rs.getInt(1)).as("PUBLIC privileges on the database").isZero();
            assertThat(rs.getInt(2)).as("PUBLIC privileges on schema public").isZero();
            assertThat(rs.getBoolean(3)).isFalse();
            assertThat(rs.getBoolean(4)).isFalse();
            assertThat(rs.getInt(5)).as("PUBLIC privileges on relations in public").isZero();
        }
    }

    /** Executes in autocommit mode (CREATE DATABASE refuses transaction blocks) and expects a privilege error. */
    private static void assertDenied(Connection c, String sql) throws SQLException {
        c.setAutoCommit(true);
        try (Statement s = c.createStatement()) {
            s.execute(sql);
            throw new AssertionError("statement was allowed but must be denied: " + sql);
        } catch (SQLException e) {
            assertThat(e.getSQLState()).as("%s -> %s", sql, e.getMessage()).isEqualTo("42501");
        }
    }
}
