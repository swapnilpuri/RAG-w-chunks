package com.rag.learning.db.it;

import com.rag.learning.db.cli.RagDbCli;
import com.rag.learning.db.conformance.ConformanceIssue;
import com.rag.learning.db.conformance.ConformanceMode;
import com.rag.learning.db.conformance.ConformanceReport;
import com.rag.learning.db.conformance.SchemaConformanceChecker;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres.CliResult;
import com.rag.learning.db.it.DisposablePostgres.Server;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AC-M1.1-02 / ARCH-001 / DEF-002 / HD-04: a fresh database is initialised by the administrator
 * bootstrap plus the explicit migration command with zero errors; the result conforms exactly
 * (full-precision vector(3072) storage, valid halfvec cosine HNSW expression index, history matching
 * the manifest); migration is repeatable; unsafe targets are refused without any change.
 */
class FreshDatabaseMigrationIT {

    private static String db;
    private static CliResult firstMigration;

    @BeforeAll
    static void migrateFreshDatabase() throws Exception {
        DisposablePostgres.require(Server.PG17);
        db = DisposablePostgres.createDatabase(Server.PG17, "fresh");
        DisposablePostgres.bootstrap(db);
        firstMigration = DisposablePostgres.cli(db, SchemaContract.ROLE_MIGRATOR, "migrate", "--expected-database", db);
    }

    @AfterAll
    static void dropDatabases() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    @Test
    void freshMigrationSucceedsWithZeroErrorsAndConforms() throws Exception {
        assertThat(firstMigration.exitCode()).as(firstMigration.output()).isEqualTo(RagDbCli.OK);
        assertThat(firstMigration.output()).contains("7 migration(s) executed, schema version 5")
                .contains("schema conformance (FULL): CONFORMS").doesNotContain("ERROR");
        try (Connection c = DisposablePostgres.admin(Server.PG17, db)) {
            ConformanceReport report = SchemaConformanceChecker.check(c, ConformanceMode.FULL);
            assertThat(report.issues()).isEmpty();
            assertThat(report.facts()).containsEntry("embedding_column_type", "vector(3072)")
                    .containsEntry("pgvector_version", "1.0.0")
                    .containsEntry("ann_index", "valid=true,ready=true")
                    .containsEntry("history_versions", "1,1.1,1.2,2,3,4,5");
            assertThat(report.facts().get("server_version")).startsWith("17.");
        }
    }

    @Test
    void historyMatchesTheManifestAndEveryObjectIsOwnedByTheSchemaOwner() throws Exception {
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement()) {
            Map<String, Integer> history = new LinkedHashMap<>();
            try (ResultSet rs = s.executeQuery("SELECT version, checksum, success, installed_by FROM flyway_schema_history "
                    + "WHERE version IS NOT NULL ORDER BY installed_rank")) {
                while (rs.next()) {
                    history.put(rs.getString(1), rs.getInt(2));
                    assertThat(rs.getBoolean(3)).isTrue();
                    assertThat(rs.getString(4)).isEqualTo(SchemaContract.ROLE_SCHEMA_OWNER);
                }
            }
            assertThat(history).containsExactlyEntriesOf(SchemaContract.migrationManifest());
            List<String> owners = new ArrayList<>();
            try (ResultSet rs = s.executeQuery("SELECT c.relname || ':' || pg_get_userbyid(c.relowner) FROM pg_class c "
                    + "WHERE c.relnamespace = 'public'::regnamespace ORDER BY 1")) {
                while (rs.next()) {
                    owners.add(rs.getString(1));
                }
            }
            assertThat(owners).isNotEmpty().allSatisfy(o -> assertThat(o).endsWith(":" + SchemaContract.ROLE_SCHEMA_OWNER));
        }
    }

    @Test
    void annIndexIsTheHalfvecCosineExpressionIndexAndStorageStaysFullPrecision() throws Exception {
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(
                     "SELECT pg_get_indexdef(i.indexrelid), i.indisvalid, i.indisready, am.amname, opc.opcname, "
                             + "pg_get_expr(i.indexprs, i.indrelid), "
                             + "(SELECT format_type(atttypid, atttypmod) FROM pg_attribute WHERE attrelid = 'document_chunks'::regclass AND attname = 'embedding') "
                             + "FROM pg_index i JOIN pg_class ic ON ic.oid = i.indexrelid JOIN pg_am am ON am.oid = ic.relam "
                             + "JOIN pg_opclass opc ON opc.oid = i.indclass[0] "
                             + "WHERE i.indexrelid = 'document_chunks_embedding_halfvec_cosine_idx'::regclass")) {
            assertThat(rs.next()).isTrue();
            assertThat(rs.getString(1)).isEqualTo(SchemaContract.ANN_INDEX_DEFINITION);
            assertThat(rs.getBoolean(2)).as("indisvalid").isTrue();
            assertThat(rs.getBoolean(3)).as("indisready").isTrue();
            assertThat(rs.getString(4)).isEqualTo("hnsw");
            assertThat(rs.getString(5)).isEqualTo("halfvec_cosine_ops");
            assertThat(rs.getString(6)).isEqualTo("(embedding)::halfvec(3072)");
            assertThat(rs.getString(7)).isEqualTo("vector(3072)");
        }
    }

    @Test
    void migrationIsRepeatableAndValidates() {
        CliResult again = DisposablePostgres.cli(db, SchemaContract.ROLE_MIGRATOR, "migrate", "--expected-database", db);
        assertThat(again.exitCode()).as(again.output()).isEqualTo(RagDbCli.OK);
        assertThat(again.output()).contains("0 migration(s) executed, schema version 5").contains("CONFORMS");
        CliResult validate = DisposablePostgres.cli(db, SchemaContract.ROLE_MIGRATOR, "validate");
        assertThat(validate.exitCode()).as(validate.output()).isEqualTo(RagDbCli.OK);
        assertThat(validate.output()).contains("flyway validation: OK");
        CliResult info = DisposablePostgres.cli(db, SchemaContract.ROLE_MIGRATOR, "info");
        assertThat(info.exitCode()).isEqualTo(RagDbCli.OK);
        assertThat(info.output()).contains("Success");
    }

    @Test
    void unsafeTargetsAreRefusedAndNothingIsWritten() throws Exception {
        // 1. A database that was never bootstrapped (no marker, no roles' access): refused.
        String raw = DisposablePostgres.createDatabase(Server.PG17, "notboot");
        Map<String, String> env = Map.of(
                "RAG_DB_URL", DisposablePostgres.url(Server.PG17, raw),
                "RAG_DB_USER", DisposablePostgres.adminUser(Server.PG17),
                "RAG_DB_PASSWORD", System.getenv("RAG_IT_ADMIN_PASSWORD"));
        CliResult superuser = DisposablePostgres.cliWithEnv(env, "migrate", "--expected-database", raw);
        assertThat(superuser.exitCode()).isEqualTo(RagDbCli.REFUSED);
        assertThat(superuser.output()).contains("identity marker").contains("superuser");
        assertNoHistory(raw);

        // 2. A bootstrapped database, but the wrong expected name, or no expected name.
        CliResult wrongName = DisposablePostgres.cli(db, SchemaContract.ROLE_MIGRATOR, "migrate", "--expected-database", "rag_studio");
        assertThat(wrongName.exitCode()).isEqualTo(RagDbCli.REFUSED);
        assertThat(wrongName.output()).contains("--expected-database is 'rag_studio'");
        CliResult missingName = DisposablePostgres.cli(db, SchemaContract.ROLE_MIGRATOR, "migrate");
        assertThat(missingName.exitCode()).isEqualTo(RagDbCli.USAGE);

        // 3. A runtime role may not migrate.
        CliResult runtime = DisposablePostgres.cli(db, SchemaContract.ROLE_INGEST, "migrate", "--expected-database", db);
        assertThat(runtime.exitCode()).isEqualTo(RagDbCli.REFUSED);
        assertThat(runtime.output()).contains("cannot assume rag_schema_owner");

        // 4. The historical legacy database name is refused even when it is a bootstrapped, disposable copy.
        DisposablePostgres.createNamedDatabase(Server.PG17, "rag_db");
        try (Connection c = DisposablePostgres.admin(Server.PG17, "rag_db"); Statement s = c.createStatement()) {
            s.execute(DisposablePostgres.resource(SchemaContract.BOOTSTRAP_SCRIPT));
        } catch (java.sql.SQLException expected) {
            assertThat(expected.getMessage()).contains("refuses database \"rag_db\"");
        }
        CliResult legacyName = DisposablePostgres.cli("rag_db", SchemaContract.ROLE_MIGRATOR, "migrate", "--expected-database", "rag_db");
        assertThat(legacyName.exitCode()).isEqualTo(RagDbCli.REFUSED);
        assertThat(legacyName.output()).contains("is protected");
        assertNoHistory("rag_db");
    }

    @Test
    void migratorCannotChangeTheSchemaWithoutExplicitlyAssumingTheOwnerRole() throws Exception {
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_MIGRATOR); Statement s = c.createStatement()) {
            try {
                s.execute("CREATE TABLE public.migrator_scratch (id int)");
                throw new AssertionError("migrator created a table without SET ROLE");
            } catch (java.sql.SQLException expected) {
                assertThat(expected.getSQLState()).isEqualTo("42501");
            }
        }
    }

    private static void assertNoHistory(String database) throws Exception {
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT count(*) FROM pg_class WHERE relnamespace = 'public'::regnamespace")) {
            rs.next();
            assertThat(rs.getInt(1)).as("relations in public of " + database).isZero();
        }
        try (Connection c = DisposablePostgres.admin(Server.PG17, database)) {
            assertThat(SchemaConformanceChecker.check(c, ConformanceMode.ADOPTION_V1_STRUCTURE).has(ConformanceIssue.Code.HISTORY_PRESENT)).isFalse();
        }
    }
}
