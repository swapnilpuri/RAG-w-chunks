package com.rag.learning.db.it;

import com.rag.learning.db.cli.RagDbCli;
import com.rag.learning.db.cli.RagFlyway;
import com.rag.learning.db.conformance.ConformanceIssue.Code;
import com.rag.learning.db.conformance.ConformanceMode;
import com.rag.learning.db.conformance.ConformanceReport;
import com.rag.learning.db.conformance.RuntimeSchemaVerifier;
import com.rag.learning.db.conformance.SchemaConformanceChecker;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres.CliResult;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.db.verify.LogicalChecksum;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * M1.1-D migration interruption and recovery on disposable databases (and the V2 locking proof):
 * a real interrupted CREATE INDEX CONCURRENTLY, transactional failure and restart, checksum mismatch,
 * schema-history inconsistency, the manual index rollback, and data preservation throughout. Recovery
 * always starts with catalog inspection; there is no blind repair.
 */
class MigrationRecoveryIT {

    private static final String MIGRATOR = SchemaContract.ROLE_MIGRATOR;

    @BeforeAll
    static void requireServer() {
        DisposablePostgres.require(Server.PG17);
    }

    @AfterAll
    static void drop() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    /** A bootstrapped database migrated to V1.2 (tables, indexes, grants) holding synthetic rows. */
    private static String databaseAtV12WithData(String purpose) throws Exception {
        String db = DisposablePostgres.createDatabase(Server.PG17, purpose);
        DisposablePostgres.bootstrap(db);
        RagFlyway.configure(DisposablePostgres.url(Server.PG17, db), MIGRATOR, DisposablePostgres.rolePassword(MIGRATOR))
                .target("1.2").load().migrate();
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_INGEST)) {
            SyntheticCorpus.insert(c, purpose, 6, 5, SchemaContract.EMBEDDING_DIMENSIONS, 42);
        }
        return db;
    }

    private static LogicalChecksum.DatabaseChecksum checksum(String db) throws SQLException {
        try (Connection c = DisposablePostgres.admin(Server.PG17, db)) {
            return LogicalChecksum.compute(c);
        }
    }

    @Test
    void flywayDefaultTransactionalLockBlocksV2WhileTheRagConfigurationCompletesIt() throws Exception {
        // Negative control (Flyway default, transaction-level advisory lock): the concurrent index build
        // waits for Flyway's own open lock transaction and never finishes on its own.
        String blockedDb = databaseAtV12WithData("lock_default");
        Flyway defaultLock = RagFlyway.configure(DisposablePostgres.url(Server.PG17, blockedDb), MIGRATOR,
                        DisposablePostgres.rolePassword(MIGRATOR))
                .configuration(Map.of("flyway.postgresql.transactional.lock", "true")).load();
        assertThat(RagFlyway.transactionalLock(defaultLock)).isTrue();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<?> blocked = executor.submit(() -> defaultLock.migrate());
        int cicPid = awaitWaitingConcurrentIndexBuild(blockedDb, 30);
        assertThat(blocked.isDone()).isFalse();
        System.out.println("V2-LOCKING-EVIDENCE flyway.postgresql.transactional.lock=true: CREATE INDEX CONCURRENTLY "
                + "(pid " + cicPid + ") waits on a virtualxid lock held by Flyway's own lock transaction");
        cancel(blockedDb, cicPid);
        assertThatThrownBy(() -> blocked.get(60, TimeUnit.SECONDS)).hasRootCauseInstanceOf(SQLException.class);
        executor.shutdownNow();

        // The configuration used by the command line (session-level lock) completes V2 promptly.
        String db = databaseAtV12WithData("lock_rag");
        LogicalChecksum.DatabaseChecksum before = checksum(db);
        long start = System.nanoTime();
        CliResult result = DisposablePostgres.cli(db, MIGRATOR, "migrate", "--expected-database", db);
        long millis = (System.nanoTime() - start) / 1_000_000;
        assertThat(result.exitCode()).as(result.output()).isEqualTo(RagDbCli.OK);
        assertThat(millis).isLessThan(120_000);
        System.out.println("V2-LOCKING-EVIDENCE flyway.postgresql.transactional.lock=false: V2 completed in " + millis + " ms");
        assertThat(checksum(db).differences(before)).isEmpty();
    }

    @Test
    void interruptedConcurrentIndexBuildIsDetectedAndRecoveredWithoutDataLoss() throws Exception {
        String db = databaseAtV12WithData("interrupted");
        LogicalChecksum.DatabaseChecksum before = checksum(db);

        // An open writer transaction makes the concurrent build wait; cancelling it interrupts the build
        // after PostgreSQL has created the (still invalid) index entry - a real interruption.
        Connection blocker = DisposablePostgres.connect(db, SchemaContract.ROLE_INGEST);
        blocker.setAutoCommit(false);
        try (Statement s = blocker.createStatement()) {
            s.execute("UPDATE document_chunks SET token_count = token_count WHERE id = 'interrupted-doc-0-chunk-1'");
        }
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Future<CliResult> migration = executor.submit(() -> DisposablePostgres.cli(db, MIGRATOR, "migrate", "--expected-database", db));
        int cicPid = awaitWaitingConcurrentIndexBuild(db, 60);
        cancel(db, cicPid);
        CliResult interrupted = migration.get(60, TimeUnit.SECONDS);
        executor.shutdownNow();
        blocker.rollback();
        blocker.close();
        assertThat(interrupted.exitCode()).isEqualTo(RagDbCli.ERROR);
        assertThat(interrupted.output()).contains("canceling statement");

        // Detection: invalid index in the catalog, failed V2 in the history; the services refuse to start
        // on a failed migration, the conformance check names both problems.
        assertThat(indexState(db)).isEqualTo("valid=false");
        try (Connection c = DisposablePostgres.admin(Server.PG17, db)) {
            ConformanceReport report = SchemaConformanceChecker.check(c, ConformanceMode.FULL);
            assertThat(report.has(Code.INDEX_INVALID)).isTrue();
            assertThat(report.has(Code.HISTORY_FAILED_MIGRATION)).isTrue();
        }
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_READER)) {
            assertThatThrownBy(() -> RuntimeSchemaVerifier.verify(c, RuntimeSchemaVerifier.Access.READ_ONLY))
                    .isInstanceOfSatisfying(RuntimeSchemaVerifier.SchemaNotReadyException.class,
                            e -> assertThat(e.report().has(Code.HISTORY_FAILED_MIGRATION)).isTrue());
        }

        // A plain retry is refused by Flyway validation (failed migration); nothing changes.
        CliResult retry = DisposablePostgres.cli(db, MIGRATOR, "migrate", "--expected-database", db);
        assertThat(retry.exitCode()).isEqualTo(RagDbCli.ERROR);
        assertThat(retry.output()).containsIgnoringCase("failed");
        CliResult validate = DisposablePostgres.cli(db, MIGRATOR, "validate");
        assertThat(validate.exitCode()).isEqualTo(RagDbCli.INVALID);
        assertThat(validate.output()).contains("FAILED_VERSIONED_MIGRATION");

        // Guarded recovery: wrong confirmation is refused; the correct one inspects, drops only the
        // positively identified invalid index, removes only the failed V2 entry; then migrate retries V2.
        CliResult wrong = DisposablePostgres.cli(db, MIGRATOR, "recover-v2", "--expected-database", db,
                "--confirm-drop-invalid-index", "chunks_document_id_idx");
        assertThat(wrong.exitCode()).isEqualTo(RagDbCli.USAGE);
        CliResult recover = DisposablePostgres.cli(db, MIGRATOR, "recover-v2", "--expected-database", db,
                "--confirm-drop-invalid-index", SchemaContract.ANN_INDEX);
        assertThat(recover.exitCode()).as(recover.output()).isEqualTo(RagDbCli.OK);
        assertThat(recover.output()).contains("inspection: V2 recorded as failed").contains("invalid (indisvalid=false");
        assertThat(indexState(db)).isEqualTo("absent");
        CliResult again = DisposablePostgres.cli(db, MIGRATOR, "migrate", "--expected-database", db);
        assertThat(again.exitCode()).as(again.output()).isEqualTo(RagDbCli.OK);
        assertThat(again.output()).contains("2 migration(s) executed, schema version 3").contains("CONFORMS");
        assertThat(indexState(db)).isEqualTo("valid=true");
        assertThat(checksum(db).differences(before)).as("data preserved through interruption and recovery").isEmpty();

        // Recovery is not repeatable on a healthy database.
        CliResult nothingToRecover = DisposablePostgres.cli(db, MIGRATOR, "recover-v2", "--expected-database", db,
                "--confirm-drop-invalid-index", SchemaContract.ANN_INDEX);
        assertThat(nothingToRecover.exitCode()).isEqualTo(RagDbCli.REFUSED);
        assertThat(indexState(db)).isEqualTo("valid=true");
    }

    @Test
    void transactionalMigrationFailureRollsBackAndARestartSucceeds() throws Exception {
        String db = DisposablePostgres.createDatabase(Server.PG17, "txfail");
        DisposablePostgres.bootstrap(db);
        Path broken = Files.createTempDirectory(Path.of(System.getProperty("user.dir")), "broken-migrations");
        Files.writeString(broken.resolve("V1__baseline_document_schema.sql"),
                DisposablePostgres.resource(SchemaContract.MIGRATION_LOCATION + "/V1__baseline_document_schema.sql"), StandardCharsets.UTF_8);
        Files.writeString(broken.resolve("V1_1__secondary_indexes.sql"),
                "CREATE INDEX chunks_document_id_idx ON document_chunks (document_id);\n"
                        + "DO $$ BEGIN RAISE EXCEPTION 'simulated failure inside a transactional migration'; END $$;\n",
                StandardCharsets.UTF_8);
        Flyway failing = RagFlyway.configure(DisposablePostgres.url(Server.PG17, db), MIGRATOR, DisposablePostgres.rolePassword(MIGRATOR))
                .locations("filesystem:" + broken).load();
        assertThatThrownBy(failing::migrate).hasMessageContaining("simulated failure");
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement()) {
            try (ResultSet rs = s.executeQuery("SELECT string_agg(version || ':' || success, ',' ORDER BY installed_rank) FROM flyway_schema_history")) {
                rs.next();
                assertThat(rs.getString(1)).as("V1.1 rolled back completely, history unchanged by it").isEqualTo("1:true");
            }
            assertThat(exists(c, "chunks_document_id_idx")).as("partial V1.1 work rolled back").isFalse();
        }
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_MIGRATOR); Statement s = c.createStatement()) {
            s.execute("SET ROLE rag_schema_owner");
            s.execute("INSERT INTO document_master (id, filename, file_type) VALUES ('kept', 'kept.md', 'md')");
        }
        CliResult restart = DisposablePostgres.cli(db, MIGRATOR, "migrate", "--expected-database", db);
        assertThat(restart.exitCode()).as(restart.output()).isEqualTo(RagDbCli.OK);
        assertThat(restart.output()).contains("4 migration(s) executed, schema version 3").contains("CONFORMS");
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT count(*) FROM document_master WHERE id = 'kept'")) {
            rs.next();
            assertThat(rs.getInt(1)).isEqualTo(1);
        }
    }

    @Test
    void checksumMismatchIsDetectedEverywhereAndNeverRepairedAutomatically() throws Exception {
        String db = DisposablePostgres.freshMigratedDatabase("checksum");
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement()) {
            s.execute("UPDATE flyway_schema_history SET checksum = checksum + 1 WHERE version = '1.1'");
        }
        CliResult validate = DisposablePostgres.cli(db, MIGRATOR, "validate");
        assertThat(validate.exitCode()).isEqualTo(RagDbCli.INVALID);
        assertThat(validate.output()).contains("CHECKSUM_MISMATCH").contains("HISTORY_CHECKSUM_MISMATCH");
        CliResult migrate = DisposablePostgres.cli(db, MIGRATOR, "migrate", "--expected-database", db);
        assertThat(migrate.exitCode()).isEqualTo(RagDbCli.ERROR);
        assertThat(migrate.output()).containsIgnoringCase("checksum mismatch");
        CliResult recover = DisposablePostgres.cli(db, MIGRATOR, "recover-v2", "--expected-database", db,
                "--confirm-drop-invalid-index", SchemaContract.ANN_INDEX);
        assertThat(recover.exitCode()).isEqualTo(RagDbCli.REFUSED);
        assertThat(recover.output()).contains("CHECKSUM_MISMATCH").contains("Investigate manually");
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_INGEST)) {
            assertThatThrownBy(() -> RuntimeSchemaVerifier.verify(c, RuntimeSchemaVerifier.Access.READ_WRITE))
                    .isInstanceOfSatisfying(RuntimeSchemaVerifier.SchemaNotReadyException.class,
                            e -> assertThat(e.report().has(Code.HISTORY_CHECKSUM_MISMATCH)).isTrue());
        }
        assertThat(indexState(db)).isEqualTo("valid=true");
    }

    @Test
    void manualIndexRollbackKeepsDataAndServicesDegradeUntilTheIndexIsRecreated() throws Exception {
        String db = databaseAtV12WithData("rollback");
        assertThat(DisposablePostgres.cli(db, MIGRATOR, "migrate", "--expected-database", db).exitCode()).isEqualTo(RagDbCli.OK);
        LogicalChecksum.DatabaseChecksum before = checksum(db);

        runManualScript(db, "db/rag-manual/rollback-ann-index.sql");
        assertThat(indexState(db)).isEqualTo("absent");
        assertThat(checksum(db).differences(before)).isEmpty();
        // History says V2 is applied but the index is missing: an inconsistency the catalog check reports.
        CliResult validate = DisposablePostgres.cli(db, MIGRATOR, "validate");
        assertThat(validate.exitCode()).isEqualTo(RagDbCli.INVALID);
        assertThat(validate.output()).contains("flyway validation: OK").contains("INDEX_MISSING");
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_READER)) {
            RuntimeSchemaVerifier.Result degraded = RuntimeSchemaVerifier.verify(c, RuntimeSchemaVerifier.Access.READ_ONLY);
            assertThat(degraded.annIndexAvailable()).as("service starts, ANN unavailable -> exact search").isFalse();
        }

        runManualScript(db, "db/rag-manual/recreate-ann-index.sql");
        assertThat(indexState(db)).isEqualTo("valid=true");
        assertThat(DisposablePostgres.cli(db, MIGRATOR, "validate").exitCode()).isEqualTo(RagDbCli.OK);
        assertThat(checksum(db).differences(before)).isEmpty();
    }

    // ------------------------------------------------------------------ helpers

    private static int awaitWaitingConcurrentIndexBuild(String db, int seconds) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        try (Connection c = DisposablePostgres.admin(Server.PG17, db);
             PreparedStatement ps = c.prepareStatement(
                     "SELECT a.pid FROM pg_stat_activity a WHERE a.datname = current_database() "
                             + "AND a.query LIKE 'CREATE INDEX CONCURRENTLY%' AND a.wait_event_type = 'Lock' "
                             + "AND EXISTS (SELECT 1 FROM pg_index i WHERE i.indexrelid = to_regclass('public." + SchemaContract.ANN_INDEX + "') "
                             + "AND NOT i.indisvalid)")) {
            while (System.nanoTime() < deadline) {
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getInt(1);
                    }
                }
                Thread.sleep(200);
            }
        }
        throw new AssertionError("no waiting CREATE INDEX CONCURRENTLY with an invalid index entry appeared");
    }

    private static void cancel(String db, int pid) throws SQLException {
        try (Connection c = DisposablePostgres.admin(Server.PG17, db);
             PreparedStatement ps = c.prepareStatement("SELECT pg_cancel_backend(?)")) {
            ps.setInt(1, pid);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                assertThat(rs.getBoolean(1)).isTrue();
            }
        }
    }

    private static String indexState(String db) throws SQLException {
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT i.indisvalid FROM pg_index i WHERE i.indexrelid = to_regclass('public."
                     + SchemaContract.ANN_INDEX + "')")) {
            return rs.next() ? "valid=" + rs.getBoolean(1) : "absent";
        }
    }

    private static boolean exists(Connection c, String relation) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery("SELECT to_regclass('public." + relation + "') IS NOT NULL")) {
            rs.next();
            return rs.getBoolean(1);
        }
    }

    /** Executes a shipped manual script statement by statement as the migrator, like psql does. */
    private static void runManualScript(String db, String resource) throws Exception {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String line : DisposablePostgres.resource(resource).split("\\R")) {
            if (line.strip().startsWith("--") || line.isBlank()) {
                continue;
            }
            current.append(line).append('\n');
            if (line.strip().endsWith(";")) {
                statements.add(current.toString());
                current.setLength(0);
            }
        }
        try (Connection c = DisposablePostgres.connect(db, MIGRATOR); Statement s = c.createStatement()) {
            for (String statement : statements) {
                s.execute(statement);
            }
        }
    }
}
