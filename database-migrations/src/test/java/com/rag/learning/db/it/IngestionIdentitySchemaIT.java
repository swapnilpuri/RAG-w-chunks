package com.rag.learning.db.it;

import com.rag.learning.db.cli.RagDbCli;
import com.rag.learning.db.cli.RagFlyway;
import com.rag.learning.db.conformance.ConformanceMode;
import com.rag.learning.db.conformance.ConformanceReport;
import com.rag.learning.db.conformance.RuntimeSchemaVerifier;
import com.rag.learning.db.conformance.SchemaConformanceChecker;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres.CliResult;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.db.verify.LogicalChecksum;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Batch 2B, V3 (HD-05, DEF-008/009/010/012) on disposable PostgreSQL 17 databases with synthetic rows only:
 * the additive migration preserves existing data (rows, identities and vectors bit for bit, hashes stay
 * NULL, status READY), the constraints enforce the identity and lifecycle rules (also under a concurrent
 * duplicate race), the runtime roles get exactly the documented job-table access, and the manual
 * rollback works when its preconditions hold and changes nothing when they do not.
 */
class IngestionIdentitySchemaIT {

    private static final String MIGRATOR = SchemaContract.ROLE_MIGRATOR;
    private static final String HASH_A = "a".repeat(64);
    private static final String HASH_B = "b".repeat(64);

    private static String fresh;

    @BeforeAll
    static void migrate() throws Exception {
        DisposablePostgres.require(Server.PG17);
        fresh = DisposablePostgres.freshMigratedDatabase("v3_fresh");
    }

    @AfterAll
    static void drop() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    private static LogicalChecksum.DatabaseChecksum checksum(String db) throws SQLException {
        try (Connection c = DisposablePostgres.admin(Server.PG17, db)) {
            return LogicalChecksum.compute(c);
        }
    }

    private static List<String> rows(Connection c, String sql) throws SQLException {
        List<String> out = new ArrayList<>();
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            int columns = rs.getMetaData().getColumnCount();
            while (rs.next()) {
                StringBuilder sb = new StringBuilder();
                for (int i = 1; i <= columns; i++) {
                    sb.append(i == 1 ? "" : "|").append(rs.getString(i));
                }
                out.add(sb.toString());
            }
        }
        return out;
    }

    private static String sqlState(ThrowingSql statement) {
        try {
            statement.run();
            return "OK";
        } catch (SQLException e) {
            return e.getSQLState();
        }
    }

    @FunctionalInterface
    private interface ThrowingSql {
        void run() throws SQLException;
    }

    // ------------------------------------------------------------------ migration of existing data

    @Test
    void v3PreservesExistingRowsIdentitiesAndVectorsAndAddsNoHashes() throws Exception {
        String db = DisposablePostgres.createDatabase(Server.PG17, "v3_upgrade");
        DisposablePostgres.bootstrap(db);
        RagFlyway.configure(DisposablePostgres.url(Server.PG17, db), MIGRATOR, DisposablePostgres.rolePassword(MIGRATOR))
                .target("2").load().migrate();
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_INGEST)) {
            SyntheticCorpus.insert(c, "pre_v3", 5, 4, SchemaContract.EMBEDDING_DIMENSIONS, 31);
        }
        LogicalChecksum.DatabaseChecksum before = checksum(db);
        List<String> identitiesBefore;
        try (Connection c = DisposablePostgres.admin(Server.PG17, db)) {
            identitiesBefore = rows(c, "SELECT dc.id, dc.document_id, dc.chunk_index, md5(dc.embedding::text) "
                    + "FROM document_chunks dc ORDER BY dc.id COLLATE \"C\"");
        }

        CliResult migrated = DisposablePostgres.cli(db, MIGRATOR, "migrate", "--expected-database", db);
        assertThat(migrated.exitCode()).as(migrated.output()).isEqualTo(RagDbCli.OK);
        assertThat(migrated.output()).contains("3 migration(s) executed, schema version 5")
                .contains("schema conformance (FULL): CONFORMS");

        assertThat(checksum(db).differences(before)).as("existing data unchanged by V3").isEmpty();
        try (Connection c = DisposablePostgres.admin(Server.PG17, db)) {
            assertThat(rows(c, "SELECT dc.id, dc.document_id, dc.chunk_index, md5(dc.embedding::text) "
                    + "FROM document_chunks dc ORDER BY dc.id COLLATE \"C\"")).isEqualTo(identitiesBefore);
            assertThat(rows(c, "SELECT count(*), count(content_hash), count(*) FILTER (WHERE status = 'READY') "
                    + "FROM document_master")).containsExactly("5|0|5");
            assertThat(rows(c, "SELECT count(*) FROM ingestion_job")).containsExactly("0");
        }
    }

    @Test
    void theFreshV3SchemaConformsAndTheRuntimeRolesAreReady() throws Exception {
        try (Connection c = DisposablePostgres.admin(Server.PG17, fresh)) {
            ConformanceReport report = SchemaConformanceChecker.check(c, ConformanceMode.FULL);
            assertThat(report.issues()).isEmpty();
            assertThat(report.facts()).containsEntry("history_versions", "1,1.1,1.2,2,3,4,5");
        }
        try (Connection c = DisposablePostgres.connect(fresh, SchemaContract.ROLE_INGEST)) {
            assertThat(RuntimeSchemaVerifier.verify(c, RuntimeSchemaVerifier.Access.READ_WRITE).runtimeRole())
                    .isEqualTo(SchemaContract.ROLE_INGEST);
        }
        try (Connection c = DisposablePostgres.connect(fresh, SchemaContract.ROLE_READER)) {
            assertThat(RuntimeSchemaVerifier.verify(c, RuntimeSchemaVerifier.Access.READ_ONLY).runtimeRole())
                    .isEqualTo(SchemaContract.ROLE_READER);
        }
    }

    @Test
    void aMissingOrAlteredV3ObjectIsReportedNotTolerated() throws Exception {
        String db = DisposablePostgres.freshMigratedDatabase("v3_drift");
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement()) {
            s.execute("DROP INDEX document_master_content_hash_key");
            s.execute("GRANT DELETE ON ingestion_job TO rag_ingest");
            s.execute("GRANT SELECT ON ingestion_job TO rag_reader");
            ConformanceReport report = SchemaConformanceChecker.check(c, ConformanceMode.FULL);
            assertThat(report.issueCodes()).contains("INDEX_MISSING", "EXCESS_PRIVILEGE");
            assertThat(report.describe()).contains("document_master_content_hash_key")
                    .contains("role rag_ingest on ingestion_job").contains("role rag_reader on ingestion_job");
        }
    }

    // ------------------------------------------------------------------ constraints

    @Test
    void identityAndLifecycleConstraints() throws Exception {
        try (Connection c = DisposablePostgres.connect(fresh, SchemaContract.ROLE_INGEST); Statement s = c.createStatement()) {
            // HD-05: the same filename with different content is a separate document record.
            s.execute("INSERT INTO document_master (id, filename, file_type, total_chunks, content_hash, status) "
                    + "VALUES ('c1', 'same.md', 'md', 1, '" + HASH_A + "', 'READY')");
            s.execute("INSERT INTO document_master (id, filename, file_type, total_chunks, content_hash, status) "
                    + "VALUES ('c2', 'same.md', 'md', 1, '" + HASH_B + "', 'READY')");
            // Identical content is one document, whatever the filename.
            assertThat(sqlState(() -> s.execute("INSERT INTO document_master (id, filename, file_type, total_chunks, "
                    + "content_hash, status) VALUES ('c3', 'other.md', 'md', 1, '" + HASH_A + "', 'PENDING')")))
                    .isEqualTo("23505");
            // Documents without a hash (all pre-V3 rows) never collide.
            s.execute("INSERT INTO document_master (id, filename, file_type, total_chunks) VALUES ('n1', 'n.md', 'md', 1)");
            s.execute("INSERT INTO document_master (id, filename, file_type, total_chunks) VALUES ('n2', 'n.md', 'md', 1)");
            // A hashed (ingested) READY document without chunks is refused (DEF-009); PENDING with zero chunks
            // is the staging state.
            assertThat(sqlState(() -> s.execute("INSERT INTO document_master (id, filename, file_type, total_chunks, "
                    + "content_hash, status) VALUES ('z1', 'z.md', 'md', 0, '" + "d".repeat(64) + "', 'READY')"))).isEqualTo("23514");
            s.execute("INSERT INTO document_master (id, filename, file_type, total_chunks, content_hash, status) "
                    + "VALUES ('p1', 'p.md', 'md', 0, '" + "e".repeat(64) + "', 'PENDING')");
            assertThat(sqlState(() -> s.execute("UPDATE document_master SET status = 'READY' WHERE id = 'p1'"))).isEqualTo("23514");
            assertThat(sqlState(() -> s.execute("UPDATE document_master SET status = 'DONE' WHERE id = 'p1'"))).isEqualTo("23514");
            assertThat(sqlState(() -> s.execute("UPDATE document_master SET content_hash = 'ABC' WHERE id = 'p1'"))).isEqualTo("23514");

            // Job records: lifecycle consistency is enforced.
            s.execute("INSERT INTO ingestion_job (id, correlation_id, filename, file_type, status) VALUES ('j1', 'corr-1', 'a.md', 'md', 'RUNNING')");
            assertThat(sqlState(() -> s.execute("UPDATE ingestion_job SET status = 'FAILED', finished_at = now() WHERE id = 'j1'")))
                    .as("FAILED needs a failure class and retryability").isEqualTo("23514");
            assertThat(sqlState(() -> s.execute("UPDATE ingestion_job SET status = 'SUCCEEDED' WHERE id = 'j1'")))
                    .as("finished jobs need finished_at").isEqualTo("23514");
            s.execute("UPDATE ingestion_job SET status = 'FAILED', failure_class = 'NO_EXTRACTABLE_TEXT', retryable = false, "
                    + "finished_at = now() WHERE id = 'j1'");
            assertThat(sqlState(() -> s.execute("INSERT INTO ingestion_job (id, correlation_id, filename, file_type, status, attempt) "
                    + "VALUES ('j2', 'corr-2', 'a.md', 'md', 'RUNNING', 0)"))).isEqualTo("23514");
            // Audit trail: the ingestion role cannot delete job records.
            assertThat(sqlState(() -> s.execute("DELETE FROM ingestion_job WHERE id = 'j1'"))).isEqualTo("42501");
            assertThat(sqlState(() -> s.execute("TRUNCATE ingestion_job"))).isEqualTo("42501");
            s.execute("DELETE FROM document_master WHERE id IN ('c1', 'c2', 'n1', 'n2', 'p1')");
        }
        try (Connection c = DisposablePostgres.connect(fresh, SchemaContract.ROLE_READER); Statement s = c.createStatement()) {
            assertThat(sqlState(() -> s.executeQuery("SELECT * FROM ingestion_job").close())).isEqualTo("42501");
            assertThat(sqlState(() -> s.executeQuery("SELECT status, content_hash FROM document_master").close())).isEqualTo("OK");
        }
    }

    @Test
    void concurrentInsertsOfIdenticalContentLeaveExactlyOneDocument() throws Exception {
        int writers = 8;
        String hash = "c".repeat(64);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(writers);
        try {
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < writers; i++) {
                int n = i;
                results.add(pool.submit((Callable<String>) () -> {
                    try (Connection c = DisposablePostgres.connect(fresh, SchemaContract.ROLE_INGEST);
                         PreparedStatement ps = c.prepareStatement("INSERT INTO document_master "
                                 + "(id, filename, file_type, total_chunks, content_hash, status) VALUES (?, ?, 'md', 0, ?, 'PENDING')")) {
                        ps.setString(1, "race-" + n);
                        ps.setString(2, "race-" + n + ".md");
                        ps.setString(3, hash);
                        start.await();
                        ps.executeUpdate();
                        return "inserted";
                    } catch (SQLException e) {
                        return e.getSQLState();
                    }
                }));
            }
            start.countDown();
            List<String> outcomes = new ArrayList<>();
            for (Future<String> f : results) {
                outcomes.add(f.get());
            }
            assertThat(outcomes).containsOnly("inserted", "23505");
            assertThat(outcomes.stream().filter("inserted"::equals).count()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
        try (Connection c = DisposablePostgres.admin(Server.PG17, fresh); Statement s = c.createStatement()) {
            assertThat(rows(c, "SELECT count(*) FROM document_master WHERE content_hash = '" + hash + "'")).containsExactly("1");
            s.execute("DELETE FROM document_master WHERE content_hash = '" + hash + "'");
        }
    }

    // ------------------------------------------------------------------ manual rollback

    private static void runRollback(String db) throws Exception {
        runManual(db, "rollback-v3.sql");
    }

    /** V3 is rolled back only after the later migrations (V5, then V4) were rolled back. */
    private static void rollbackToV3(String db) throws Exception {
        runManual(db, "rollback-v5.sql");
        runManual(db, "rollback-v4.sql");
    }

    private static void runManual(String db, String script) throws Exception {
        try (Connection c = DisposablePostgres.connect(db, MIGRATOR); Statement s = c.createStatement()) {
            s.execute("SET ROLE " + SchemaContract.ROLE_SCHEMA_OWNER);
            s.execute(DisposablePostgres.resource("db/rag-manual/" + script));
        }
    }

    @Test
    void theManualRollbackRestoresTheV2SchemaAndKeepsDocumentsAndChunks() throws Exception {
        String db = DisposablePostgres.freshMigratedDatabase("v3_rollback");
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_INGEST)) {
            SyntheticCorpus.insert(c, "rb", 3, 3, SchemaContract.EMBEDDING_DIMENSIONS, 5);
        }
        rollbackToV3(db);
        LogicalChecksum.DatabaseChecksum before = checksum(db);
        runRollback(db);
        try (Connection c = DisposablePostgres.admin(Server.PG17, db)) {
            ConformanceReport report = SchemaConformanceChecker.check(c, ConformanceMode.FULL);
            // The V2-shaped schema now lacks V3, exactly as a build at V2 expects (this build reports it).
            assertThat(report.issueCodes()).contains("HISTORY_VERSION_MISSING", "TABLE_MISSING")
                    .doesNotContain("UNEXPECTED_RELATION", "UNEXPECTED_COLUMN", "HISTORY_CHECKSUM_MISMATCH");
            assertThat(rows(c, "SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = 'document_master_filename_key'"))
                    .containsExactly("UNIQUE (filename)");
            assertThat(rows(c, "SELECT string_agg(version, ',' ORDER BY installed_rank) FROM flyway_schema_history"))
                    .containsExactly("1,1.1,1.2,2");
        }
        assertThat(checksum(db).differences(before)).as("documents and chunks kept").isEmpty();

        // Forward again: V3, V4 and V5 re-apply cleanly.
        CliResult again = DisposablePostgres.cli(db, MIGRATOR, "migrate", "--expected-database", db);
        assertThat(again.exitCode()).as(again.output()).isEqualTo(RagDbCli.OK);
        assertThat(again.output()).contains("3 migration(s) executed, schema version 5").contains("CONFORMS");
    }

    @Test
    void theManualRollbackRefusesDuplicateFilenamesOrPendingDocumentsAndChangesNothing() throws Exception {
        String db = DisposablePostgres.freshMigratedDatabase("v3_rb_refused");
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_INGEST); Statement s = c.createStatement()) {
            s.execute("INSERT INTO document_master (id, filename, file_type, total_chunks, content_hash) VALUES ('d1', 'dup.md', 'md', 1, '" + HASH_A + "')");
            s.execute("INSERT INTO document_master (id, filename, file_type, total_chunks, content_hash) VALUES ('d2', 'dup.md', 'md', 1, '" + HASH_B + "')");
        }
        rollbackToV3(db);
        List<String> catalog = DisposablePostgres.catalogSnapshot(Server.PG17, db);
        assertThatThrownBy(() -> runRollback(db)).hasMessageContaining("occur more than once");
        assertThat(DisposablePostgres.catalogSnapshot(Server.PG17, db)).isEqualTo(catalog);

        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_INGEST); Statement s = c.createStatement()) {
            s.execute("DELETE FROM document_master WHERE id = 'd2'");
            s.execute("INSERT INTO document_master (id, filename, file_type, total_chunks, status) VALUES ('p', 'p.md', 'md', 0, 'PENDING')");
        }
        catalog = DisposablePostgres.catalogSnapshot(Server.PG17, db);
        assertThatThrownBy(() -> runRollback(db)).hasMessageContaining("not READY");
        assertThat(DisposablePostgres.catalogSnapshot(Server.PG17, db)).isEqualTo(catalog);
    }
}
