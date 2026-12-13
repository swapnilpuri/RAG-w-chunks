package com.rag.learning.db.it;

import com.rag.learning.db.cli.OperationBoundary;
import com.rag.learning.db.cli.RagDbCli;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres.CliResult;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.db.verify.LogicalChecksum;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * REV-B1-01: the adoption maintenance boundary, on disposable V0b fixtures (synthetic data only).
 *
 * <p>Proves prevention, not only detection: while adoption verifies the backup and records the baseline,
 * the runtime roles cannot connect, every write (even an administrator's) is blocked, and a concurrent
 * migrate or adopt is refused. Adoption is refused while another session is connected, a session that
 * appears after the baseline stops it before the migrations, and CONNECT is restored in every outcome.
 */
class AdoptionBoundaryIT {

    @BeforeAll
    static void requireServer() {
        DisposablePostgres.require(Server.PG17);
    }

    @AfterAll
    static void drop() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    /** A bootstrapped V0b fixture with a verified backup, ready for adoption. */
    private record Prepared(String db, Path backup, Path manifest, LogicalChecksum.DatabaseChecksum original) {
    }

    private static Prepared prepare(String purpose) throws Exception {
        String db = LegacyAdoptionIT.v0bDatabase(purpose);
        LogicalChecksum.DatabaseChecksum original = LegacyAdoptionIT.checksum(Server.PG17, db);
        Path dir = LegacyAdoptionIT.workDir(purpose);
        LegacyAdoptionIT.Backup backup = LegacyAdoptionIT.backupAndRestore(db, dir);
        Path manifest = dir.resolve("backup.manifest");
        CliResult verified = LegacyAdoptionIT.verifyRestore(db, backup, manifest);
        assertThat(verified.exitCode()).as(verified.output()).isEqualTo(RagDbCli.OK);
        DisposablePostgres.bootstrap(db);
        return new Prepared(db, backup.file(), manifest, original);
    }

    private static CliResult adopt(Prepared p, RagDbCli.PhaseObserver observer) {
        return DisposablePostgres.cliWithEnv(LegacyAdoptionIT.migratorEnv(p.db()), observer, "adopt",
                "--expected-database", p.db(), "--backup-file", p.backup().toString(),
                "--backup-manifest", p.manifest().toString());
    }

    private static String sqlState(ThrowingRunnable action) {
        try {
            action.run();
            return "no error";
        } catch (SQLException e) {
            return e.getSQLState();
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws SQLException;
    }

    private static void assertRuntimeRolesCanConnect(String db) throws SQLException {
        for (String role : List.of(SchemaContract.ROLE_INGEST, SchemaContract.ROLE_READER)) {
            try (Connection c = DisposablePostgres.connect(db, role)) {
                assertThat(c.isValid(5)).as(role + " can connect again").isTrue();
            }
        }
    }

    private static List<String> history(String db) throws SQLException {
        List<String> rows = new ArrayList<>();
        if (!LegacyAdoptionIT.historyPresent(Server.PG17, db)) {
            return rows;
        }
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT version || '/' || type FROM flyway_schema_history ORDER BY installed_rank")) {
            while (rs.next()) {
                rows.add(rs.getString(1));
            }
        }
        return rows;
    }

    @Test
    void adoptionIsRefusedWhileAServiceSessionIsConnectedAndSucceedsOnceItIsGone() throws Exception {
        Prepared p = prepare("adb_session");
        try (Connection service = DisposablePostgres.connect(p.db(), SchemaContract.ROLE_INGEST)) {
            assertThat(service.isValid(5)).isTrue();
            CliResult refused = adopt(p, RagDbCli.NO_OBSERVER);
            assertThat(refused.exitCode()).as(refused.output()).isEqualTo(RagDbCli.REFUSED);
            assertThat(refused.output()).contains("other session(s) are connected").contains("user rag_ingest");
        }
        assertThat(history(p.db())).isEmpty();
        assertThat(LegacyAdoptionIT.checksum(Server.PG17, p.db()).differences(p.original())).isEmpty();
        assertRuntimeRolesCanConnect(p.db()); // CONNECT restored after the refusal

        CliResult adopted = adopt(p, RagDbCli.NO_OBSERVER);
        assertThat(adopted.exitCode()).as(adopted.output()).isEqualTo(RagDbCli.OK);
        assertThat(adopted.output()).contains("maintenance boundary").contains("verified under write-blocking table locks");
        assertRuntimeRolesCanConnect(p.db());
    }

    @Test
    void duringVerificationAndBaselineServicesCannotConnectWritesBlockAndConcurrentOperationsAreRefused() throws Exception {
        Prepared p = prepare("adb_window");
        List<String> observed = new ArrayList<>();
        RagDbCli.PhaseObserver observer = phase -> {
            if (!RagDbCli.PHASE_ADOPT_VERIFIED_UNDER_LOCK.equals(phase)) {
                return;
            }
            observed.add("ingest-connect " + sqlState(() -> DisposablePostgres.connect(p.db(), SchemaContract.ROLE_INGEST).close()));
            observed.add("reader-connect " + sqlState(() -> DisposablePostgres.connect(p.db(), SchemaContract.ROLE_READER).close()));
            try (Connection admin = DisposablePostgres.admin(Server.PG17, p.db()); Statement s = admin.createStatement()) {
                s.execute("SET lock_timeout = '1s'");
                try (ResultSet rs = s.executeQuery("SELECT count(*) FROM document_chunks")) {
                    rs.next();
                    observed.add("admin-read rows=" + rs.getInt(1));
                }
                observed.add("admin-update " + sqlState(() -> s.executeUpdate(
                        "UPDATE document_master SET total_chunks = total_chunks + 1")));
                observed.add("admin-insert " + sqlState(() -> s.executeUpdate(
                        "INSERT INTO document_master (id, filename, file_type) VALUES ('intruder', 'intruder.md', 'md')")));
                observed.add("admin-delete " + sqlState(() -> s.executeUpdate("DELETE FROM document_chunks")));
            }
            CliResult migrate = DisposablePostgres.cliWithEnv(LegacyAdoptionIT.migratorEnv(p.db()), "migrate",
                    "--expected-database", p.db());
            observed.add("concurrent-migrate " + migrate.exitCode() + " " + migrate.output().contains("another migration operation"));
            CliResult secondAdopt = adopt(p, RagDbCli.NO_OBSERVER);
            observed.add("concurrent-adopt " + secondAdopt.exitCode() + " " + secondAdopt.output().contains("another migration operation"));
        };

        CliResult adopted = adopt(p, observer);

        assertThat(adopted.exitCode()).as(adopted.output()).isEqualTo(RagDbCli.OK);
        assertThat(observed).containsExactly(
                "ingest-connect 42501",
                "reader-connect 42501",
                "admin-read rows=" + LegacyAdoptionIT.DOCS * LegacyAdoptionIT.CHUNKS,
                "admin-update 55P03",
                "admin-insert 55P03",
                "admin-delete 55P03",
                "concurrent-migrate " + RagDbCli.REFUSED + " true",
                "concurrent-adopt " + RagDbCli.REFUSED + " true");
        assertThat(LegacyAdoptionIT.checksum(Server.PG17, p.db()).differences(p.original())).isEmpty();
        assertThat(history(p.db())).containsExactly("1/BASELINE", "1.1/SQL", "1.2/SQL", "2/SQL", "3/SQL", "4/SQL", "5/SQL");
        assertRuntimeRolesCanConnect(p.db());
    }

    @Test
    void aSessionThatAppearsAfterTheBaselineStopsAdoptionBeforeTheMigrations() throws Exception {
        Prepared p = prepare("adb_after");
        AtomicReference<Connection> intruder = new AtomicReference<>();
        RagDbCli.PhaseObserver observer = phase -> {
            if (RagDbCli.PHASE_ADOPT_BASELINED.equals(phase)) {
                // An administrator bypasses the runbook: superusers cannot be locked out by the tool.
                Connection admin = DisposablePostgres.admin(Server.PG17, p.db());
                intruder.set(admin);
                try (Statement s = admin.createStatement()) {
                    s.executeUpdate("UPDATE document_master SET total_chunks = total_chunks + 1 WHERE id = 'adb_after-doc-0'");
                }
            }
        };
        try {
            CliResult adopted = adopt(p, observer);
            assertThat(adopted.exitCode()).as(adopted.output()).isEqualTo(RagDbCli.ERROR);
            assertThat(adopted.output()).contains("BOUNDARY VIOLATED after the baseline").contains("migrations were not run");
        } finally {
            if (intruder.get() != null) {
                intruder.get().close();
            }
        }
        assertThat(history(p.db())).containsExactly("1/BASELINE");
        assertRuntimeRolesCanConnect(p.db());
    }

    @Test
    void migrateIsRefusedWhileAnotherMigrationOperationHoldsTheOperationLock() throws Exception {
        String db = DisposablePostgres.createDatabase(Server.PG17, "adb_lock");
        DisposablePostgres.bootstrap(db);
        try (Connection other = DisposablePostgres.connect(db, SchemaContract.ROLE_MIGRATOR);
             PreparedStatement lock = other.prepareStatement("SELECT pg_advisory_lock(?)")) {
            lock.setLong(1, OperationBoundary.OPERATION_LOCK_KEY);
            lock.executeQuery().close();
            CliResult refused = DisposablePostgres.cli(db, SchemaContract.ROLE_MIGRATOR, "migrate", "--expected-database", db);
            assertThat(refused.exitCode()).as(refused.output()).isEqualTo(RagDbCli.REFUSED);
            assertThat(refused.output()).contains("another migration operation");
            CliResult recover = DisposablePostgres.cli(db, SchemaContract.ROLE_MIGRATOR, "recover-v2", "--expected-database", db,
                    "--confirm-drop-invalid-index", SchemaContract.ANN_INDEX);
            assertThat(recover.exitCode()).as(recover.output()).isEqualTo(RagDbCli.REFUSED);
            assertThat(recover.output()).contains("another migration operation");
        }
        assertThat(history(db)).isEmpty();
        CliResult migrated = DisposablePostgres.cli(db, SchemaContract.ROLE_MIGRATOR, "migrate", "--expected-database", db);
        assertThat(migrated.exitCode()).as(migrated.output()).isEqualTo(RagDbCli.OK);
    }
}
