package com.rag.learning.db.it;

import com.rag.learning.db.cli.RagDbCli;
import com.rag.learning.db.conformance.ConformanceIssue.Code;
import com.rag.learning.db.conformance.ConformanceMode;
import com.rag.learning.db.conformance.ConformanceReport;
import com.rag.learning.db.conformance.RuntimeSchemaVerifier;
import com.rag.learning.db.conformance.SchemaConformanceChecker;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres.CliResult;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.db.verify.BackupManifest;
import com.rag.learning.db.verify.LogicalChecksum;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * M1.1-D synthetic legacy recovery (AC-M1.1-06 evidence). Two historical schemas, reproduced from the
 * repository's own init.sql history on disposable fixture databases with generated data only:
 * <ul>
 *   <li>V0a (git 7bba3a1): vector(768), IVFFlat, no migration history, pgvector 0.5.1 on PostgreSQL 15.
 *       It must be rejected with no side effects.</li>
 *   <li>V0b (git 43d1e36, identical to the retired init.sql): vector(3072); its HNSW statement fails
 *       (2000-dimension limit), so the ANN index is missing. It is adopted only after a structural check,
 *       a pg_dump backup restored into a separate database and verified by logical checksums, and an
 *       explicit baseline at V1; data must be preserved bit for bit.</li>
 * </ul>
 * No real or legacy database is touched: every database here is created by this run and dropped by it.
 */
class LegacyAdoptionIT {

    private static final String V0A = "legacy-fixtures/V0a_init_7bba3a1.sql";
    private static final String V0B = "legacy-fixtures/V0b_init_43d1e36.sql";
    private static final String MIGRATOR = SchemaContract.ROLE_MIGRATOR;
    private static final long SEED = 20260826L;
    private static final int DOCS = 5;
    private static final int CHUNKS = 6;
    private static final Pattern SAFE = Pattern.compile("^[a-z0-9_]+$");

    @BeforeAll
    static void requireServers() {
        DisposablePostgres.require(Server.PG17);
        DisposablePostgres.require(Server.LEGACY_PG15);
    }

    @AfterAll
    static void drop() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    // ------------------------------------------------------------------ fixtures

    /**
     * Applies a historical init.sql the way the retired docker-entrypoint initdb hook did (psql without
     * ON_ERROR_STOP: each statement on its own, a failing statement does not stop the rest). Returns the
     * error messages of the statements that failed.
     */
    private static List<String> applyHistoricalInitSql(Server server, String db, String resource) throws Exception {
        List<String> failures = new ArrayList<>();
        String sql = DisposablePostgres.resource(resource).replaceAll("(?m)--.*$", "");
        try (Connection c = DisposablePostgres.admin(server, db); Statement s = c.createStatement()) {
            for (String statement : sql.split(";")) {
                if (statement.isBlank()) {
                    continue;
                }
                try {
                    s.execute(statement);
                } catch (SQLException e) {
                    failures.add(e.getMessage());
                }
            }
        }
        return failures;
    }

    private static String v0bDatabase(String purpose) throws Exception {
        String db = DisposablePostgres.createDatabase(Server.PG17, purpose);
        List<String> failures = applyHistoricalInitSql(Server.PG17, db, V0B);
        // The only failing statement is the historical HNSW index on vector(3072).
        assertThat(failures).hasSize(1);
        assertThat(failures.get(0)).contains("2000 dimensions");
        try (Connection c = DisposablePostgres.admin(Server.PG17, db)) {
            SyntheticCorpus.insert(c, purpose, DOCS, CHUNKS, SchemaContract.EMBEDDING_DIMENSIONS, SEED);
        }
        return db;
    }

    private static Map<String, String> adminEnv(String db) {
        Map<String, String> env = new HashMap<>();
        env.put("RAG_DB_URL", DisposablePostgres.url(Server.PG17, db));
        env.put("RAG_DB_USER", DisposablePostgres.adminUser(Server.PG17));
        env.put("RAG_DB_PASSWORD", System.getenv("RAG_IT_ADMIN_PASSWORD"));
        env.put("RAG_RESTORED_DB_PASSWORD", System.getenv("RAG_IT_ADMIN_PASSWORD"));
        return env;
    }

    private static Map<String, String> migratorEnv(String db) {
        Map<String, String> env = new HashMap<>();
        env.put("RAG_DB_URL", DisposablePostgres.url(Server.PG17, db));
        env.put("RAG_DB_USER", MIGRATOR);
        env.put("RAG_DB_PASSWORD", DisposablePostgres.rolePassword(MIGRATOR));
        return env;
    }

    private static LogicalChecksum.DatabaseChecksum checksum(Server server, String db) throws SQLException {
        try (Connection c = DisposablePostgres.admin(server, db)) {
            return LogicalChecksum.compute(c);
        }
    }

    /** A pg_dump (custom format) of the database, copied to the runner, and restored into a new database. */
    private record Backup(Path file, String restoredDatabase) {
    }

    private static Backup backupAndRestore(String db, Path dir) throws Exception {
        String admin = DisposablePostgres.adminUser(Server.PG17);
        assertThat(db).matches(SAFE);
        assertThat(admin).matches(SAFE);
        String serverFile = "/tmp/" + db + ".dump";
        Path local = dir.resolve(db + ".dump");
        // pg_dump/pg_restore run inside the disposable fixture container (same 17.x client as the server)
        // over its local socket; the runner never needs database client binaries.
        try (Connection c = DisposablePostgres.admin(Server.PG17, DisposablePostgres.adminDatabase(Server.PG17));
             Statement s = c.createStatement()) {
            s.execute("COPY (SELECT 1) TO PROGRAM 'pg_dump -U " + admin + " -d " + db + " -Fc -f " + serverFile + "'");
            try (ResultSet rs = s.executeQuery("SELECT pg_read_binary_file('" + serverFile + "')")) {
                rs.next();
                Files.write(local, rs.getBytes(1));
            }
        }
        String restored = DisposablePostgres.createDatabase(Server.PG17, "restored");
        try (Connection c = DisposablePostgres.admin(Server.PG17, DisposablePostgres.adminDatabase(Server.PG17));
             Statement s = c.createStatement()) {
            s.execute("COPY (SELECT 1) TO PROGRAM 'pg_restore -U " + admin + " -d " + restored
                    + " --no-owner --no-acl --exit-on-error " + serverFile + "'");
        }
        assertThat(Files.size(local)).isPositive();
        return new Backup(local, restored);
    }

    private static CliResult verifyRestore(String db, Backup backup, Path manifest) {
        return DisposablePostgres.cliWithEnv(adminEnv(db), "verify-restore",
                "--restored-url", DisposablePostgres.url(Server.PG17, backup.restoredDatabase()),
                "--restored-user", DisposablePostgres.adminUser(Server.PG17),
                "--backup-file", backup.file().toString(), "--manifest", manifest.toString());
    }

    private static CliResult adopt(String db, Path backupFile, Path manifest) {
        return DisposablePostgres.cliWithEnv(migratorEnv(db), "adopt", "--expected-database", db,
                "--backup-file", backupFile.toString(), "--backup-manifest", manifest.toString());
    }

    private static boolean historyPresent(Server server, String db) throws SQLException {
        try (Connection c = DisposablePostgres.admin(server, db); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT to_regclass('public." + SchemaContract.HISTORY_TABLE + "') IS NOT NULL")) {
            rs.next();
            return rs.getBoolean(1);
        }
    }

    private static Path workDir(String name) throws IOException {
        return Files.createTempDirectory(Path.of(System.getProperty("user.dir")), name);
    }

    /** Catalog snapshot used to prove that a rejected database was left exactly as it was. */
    private static List<String> catalogSnapshot(Server server, String db) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (Connection c = DisposablePostgres.admin(server, db); Statement s = c.createStatement()) {
            for (String q : List.of(
                    "SELECT 'rel ' || c.relname || ' ' || c.relkind::text || ' ' || pg_get_userbyid(c.relowner) FROM pg_class c "
                            + "WHERE c.relnamespace = 'public'::regnamespace ORDER BY 1",
                    "SELECT 'idx ' || pg_get_indexdef(indexrelid) FROM pg_index WHERE indrelid IN "
                            + "('public.document_master'::regclass, 'public.document_chunks'::regclass) ORDER BY 1",
                    "SELECT 'ext ' || extname || ' ' || extversion FROM pg_extension ORDER BY 1",
                    "SELECT 'role ' || rolname FROM pg_roles WHERE rolname IN "
                            + "('rag_schema_owner', 'rag_migrator', 'rag_ingest', 'rag_reader') ORDER BY 1",
                    "SELECT 'db ' || datname || ' ' || pg_get_userbyid(datdba) || ' ' "
                            + "|| coalesce(shobj_description(oid, 'pg_database'), '<no comment>') "
                            + "FROM pg_database WHERE datname = current_database()",
                    "SELECT 'nsp ' || nspname || ' ' || pg_get_userbyid(nspowner) || ' ' || coalesce(nspacl::text, '<default>') "
                            + "FROM pg_namespace WHERE nspname = 'public'")) {
                try (ResultSet rs = s.executeQuery(q)) {
                    while (rs.next()) {
                        rows.add(rs.getString(1));
                    }
                }
            }
        }
        return rows;
    }

    /** Every stored vector must equal the generated one bit for bit (no truncation, padding or rounding). */
    private static void assertVectorsBitIdentical(String db, String prefix, int dimensions) throws SQLException {
        int checked = 0;
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT id, embedding::text FROM document_chunks "
                     + "WHERE id LIKE '" + prefix + "-doc-%' AND embedding IS NOT NULL ORDER BY id")) {
            while (rs.next()) {
                String id = rs.getString(1);
                int doc = Integer.parseInt(id.substring((prefix + "-doc-").length(), id.indexOf("-chunk-")));
                int chunk = Integer.parseInt(id.substring(id.indexOf("-chunk-") + "-chunk-".length()));
                float[] expected = SyntheticCorpus.vector(SEED, doc * CHUNKS + chunk, dimensions);
                String text = rs.getString(2);
                String[] parts = text.substring(1, text.length() - 1).split(",");
                assertThat(parts).hasSize(dimensions);
                for (int i = 0; i < dimensions; i++) {
                    if (Float.floatToIntBits(Float.parseFloat(parts[i])) != Float.floatToIntBits(expected[i])) {
                        throw new AssertionError(id + " component " + i + ": stored " + parts[i] + " expected " + expected[i]);
                    }
                }
                checked++;
            }
        }
        int total = DOCS * CHUNKS;
        int nullEmbeddings = (int) java.util.stream.IntStream.range(0, total).filter(n -> n % 7 == 6).count();
        assertThat(checked).isEqualTo(total - nullEmbeddings);
    }

    // ------------------------------------------------------------------ V0a

    @Test
    void v0aLegacySchemaOnPostgres15IsRejectedWithoutSideEffects() throws Exception {
        String db = DisposablePostgres.createDatabase(Server.LEGACY_PG15, "v0a");
        assertThat(applyHistoricalInitSql(Server.LEGACY_PG15, db, V0A)).isEmpty();
        try (Connection c = DisposablePostgres.admin(Server.LEGACY_PG15, db)) {
            SyntheticCorpus.insert(c, "v0a", DOCS, CHUNKS, 768, SEED);
        }
        List<String> catalogBefore = catalogSnapshot(Server.LEGACY_PG15, db);
        LogicalChecksum.DatabaseChecksum dataBefore = checksum(Server.LEGACY_PG15, db);
        assertThat(catalogBefore).anyMatch(r -> r.contains("USING ivfflat (embedding vector_cosine_ops)"));
        assertThat(catalogBefore).contains("ext vector 0.5.1");

        // 1. Structural check: rejected, with the incompatibilities named.
        try (Connection c = DisposablePostgres.admin(Server.LEGACY_PG15, db)) {
            ConformanceReport report = SchemaConformanceChecker.check(c, ConformanceMode.ADOPTION_V1_STRUCTURE);
            System.out.print(report.describe());
            assertThat(report.conforms()).isFalse();
            assertThat(report.has(Code.SERVER_VERSION_UNSUPPORTED)).isTrue();
            assertThat(report.has(Code.EXTENSION_VERSION_UNSUPPORTED)).isTrue();
            assertThat(report.has(Code.EMBEDDING_DIMENSION_INCOMPATIBLE)).isTrue();
            assertThat(report.has(Code.UNEXPECTED_INDEX)).isTrue();
        }

        // 2. Every changing command refuses before changing anything.
        Map<String, String> env = new HashMap<>();
        env.put("RAG_DB_URL", DisposablePostgres.url(Server.LEGACY_PG15, db));
        env.put("RAG_DB_USER", DisposablePostgres.adminUser(Server.LEGACY_PG15));
        env.put("RAG_DB_PASSWORD", System.getenv("RAG_IT_LEGACY_ADMIN_PASSWORD"));
        CliResult structure = DisposablePostgres.cliWithEnv(env, "conformance", "--mode", "structure");
        assertThat(structure.exitCode()).isEqualTo(RagDbCli.REFUSED);
        CliResult migrate = DisposablePostgres.cliWithEnv(env, "migrate", "--expected-database", db);
        assertThat(migrate.exitCode()).isEqualTo(RagDbCli.REFUSED);
        assertThat(migrate.output()).contains("PostgreSQL 17 or newer is required").contains("superuser")
                .contains("not been bootstrapped");
        Path dir = workDir("v0a");
        Path fakeBackup = Files.writeString(dir.resolve("none.dump"), "not a backup");
        Path fakeManifest = Files.writeString(dir.resolve("none.manifest"), "verification=PASSED\n");
        CliResult adoptAttempt = DisposablePostgres.cliWithEnv(env, "adopt", "--expected-database", db,
                "--backup-file", fakeBackup.toString(), "--backup-manifest", fakeManifest.toString());
        assertThat(adoptAttempt.exitCode()).isEqualTo(RagDbCli.REFUSED);

        // 3. The administrator bootstrap refuses PostgreSQL 15 as a whole (single transaction).
        try (Connection c = DisposablePostgres.admin(Server.LEGACY_PG15, db); Statement s = c.createStatement()) {
            String bootstrap = DisposablePostgres.resource(SchemaContract.BOOTSTRAP_SCRIPT);
            assertThatThrownBy(() -> s.execute(bootstrap)).isInstanceOf(SQLException.class)
                    .hasMessageContaining("requires PostgreSQL 17 or newer");
        }

        // 4. No side effects: catalog and data identical, no history, no roles, no marker.
        assertThat(catalogSnapshot(Server.LEGACY_PG15, db)).isEqualTo(catalogBefore);
        assertThat(checksum(Server.LEGACY_PG15, db).differences(dataBefore)).isEmpty();
        assertThat(historyPresent(Server.LEGACY_PG15, db)).isFalse();
        assertThat(catalogBefore).noneMatch(r -> r.startsWith("role "));
    }

    @Test
    void v0bShapeOnTheLegacyServerIsAlsoRejectedBecauseUpgradesAreOutOfScope() throws Exception {
        String db = DisposablePostgres.createDatabase(Server.LEGACY_PG15, "v0b_pg15");
        List<String> failures = applyHistoricalInitSql(Server.LEGACY_PG15, db, V0B);
        assertThat(failures).hasSize(1);
        assertThat(failures.get(0)).contains("2000 dimensions");
        List<String> before = catalogSnapshot(Server.LEGACY_PG15, db);
        try (Connection c = DisposablePostgres.admin(Server.LEGACY_PG15, db)) {
            ConformanceReport report = SchemaConformanceChecker.check(c, ConformanceMode.ADOPTION_V1_STRUCTURE);
            assertThat(report.conforms()).isFalse();
            assertThat(report.has(Code.SERVER_VERSION_UNSUPPORTED)).isTrue();
            assertThat(report.has(Code.EXTENSION_VERSION_UNSUPPORTED)).isTrue();
            assertThat(report.has(Code.EMBEDDING_DIMENSION_INCOMPATIBLE)).isFalse();
        }
        assertThat(catalogSnapshot(Server.LEGACY_PG15, db)).isEqualTo(before);
    }

    // ------------------------------------------------------------------ V0b adoption

    @Test
    void v0bAsDeployedIsAdoptedAfterAVerifiedBackupWithDataPreservedBitForBit() throws Exception {
        String db = v0bDatabase("v0b");
        LogicalChecksum.DatabaseChecksum original = checksum(Server.PG17, db);
        assertThat(original.tables().get(SchemaContract.CHUNK_TABLE).rows()).isEqualTo(DOCS * CHUNKS);

        // 1. Read-only structural check before anything else: V1-compatible, no ANN index.
        CliResult structure = DisposablePostgres.cliWithEnv(adminEnv(db), "conformance", "--mode", "structure");
        assertThat(structure.exitCode()).as(structure.output()).isEqualTo(RagDbCli.OK);

        // 2. Backup, restore into a separate database, verify by logical checksums.
        Path dir = workDir("v0b");
        Backup backup = backupAndRestore(db, dir);
        Path manifest = dir.resolve("backup.manifest");
        CliResult verified = verifyRestore(db, backup, manifest);
        assertThat(verified.exitCode()).as(verified.output()).isEqualTo(RagDbCli.OK);
        BackupManifest m = BackupManifest.read(manifest);
        assertThat(m.passed()).isTrue();
        assertThat(m.get("database")).isEqualTo(db);
        assertThat(m.get("backup_sha256")).isEqualTo(BackupManifest.sha256(backup.file()));
        assertThat(checksum(Server.PG17, backup.restoredDatabase()).differences(original)).isEmpty();

        // 3. Administrator bootstrap (roles, ownership, marker); data untouched.
        DisposablePostgres.bootstrap(db);
        assertThat(checksum(Server.PG17, db).differences(original)).isEmpty();
        CliResult adoption = DisposablePostgres.cliWithEnv(migratorEnv(db), "conformance", "--mode", "adoption");
        assertThat(adoption.exitCode()).as(adoption.output()).isEqualTo(RagDbCli.OK);

        // 4. Explicit adoption: baseline at V1, then V1.1, V1.2 and V2.
        CliResult adopted = adopt(db, backup.file(), manifest);
        assertThat(adopted.exitCode()).as(adopted.output()).isEqualTo(RagDbCli.OK);
        assertThat(adopted.output()).contains("baselined at version 1")
                .contains("3 migration(s) executed, schema version 2")
                .contains("row counts and content checksums unchanged");

        // 5. Data preserved: logical checksums and every vector bit for bit; full conformance; runtime ready.
        assertThat(checksum(Server.PG17, db).differences(original)).isEmpty();
        assertVectorsBitIdentical(db, "v0b", SchemaContract.EMBEDDING_DIMENSIONS);
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT version, type, success FROM " + SchemaContract.HISTORY_TABLE
                     + " ORDER BY installed_rank")) {
            List<String> history = new ArrayList<>();
            while (rs.next()) {
                history.add(rs.getString(1) + "/" + rs.getString(2) + "/" + rs.getBoolean(3));
            }
            assertThat(history).containsExactly("1/BASELINE/true", "1.1/SQL/true", "1.2/SQL/true", "2/SQL/true");
        }
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_READER)) {
            RuntimeSchemaVerifier.Result ready = RuntimeSchemaVerifier.verify(c, RuntimeSchemaVerifier.Access.READ_ONLY);
            assertThat(ready.annIndexAvailable()).isTrue();
        }
        CliResult validate = DisposablePostgres.cliWithEnv(migratorEnv(db), "validate");
        assertThat(validate.exitCode()).as(validate.output()).isEqualTo(RagDbCli.OK);
        // The original V0b index set is kept (V1.1 verified the two equivalent secondary indexes in place).
        assertThat(catalogSnapshot(Server.PG17, db)).anyMatch(r -> r.contains("CREATE INDEX chunks_document_id_idx"));
    }

    @Test
    void v0bWithoutSecondaryIndexesIsAdoptedAndV11CreatesThem() throws Exception {
        String db = v0bDatabase("v0b_noidx");
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement()) {
            s.execute("DROP INDEX chunks_document_id_idx");
            s.execute("DROP INDEX document_master_filename_idx");
        }
        LogicalChecksum.DatabaseChecksum original = checksum(Server.PG17, db);
        Path dir = workDir("v0b-noidx");
        Backup backup = backupAndRestore(db, dir);
        Path manifest = dir.resolve("backup.manifest");
        assertThat(verifyRestore(db, backup, manifest).exitCode()).isEqualTo(RagDbCli.OK);
        DisposablePostgres.bootstrap(db);
        CliResult adopted = adopt(db, backup.file(), manifest);
        assertThat(adopted.exitCode()).as(adopted.output()).isEqualTo(RagDbCli.OK);
        assertThat(checksum(Server.PG17, db).differences(original)).isEmpty();
        assertVectorsBitIdentical(db, "v0b_noidx", SchemaContract.EMBEDDING_DIMENSIONS);
        try (Connection c = DisposablePostgres.admin(Server.PG17, db)) {
            ConformanceReport full = SchemaConformanceChecker.check(c, ConformanceMode.FULL);
            assertThat(full.conforms()).as(full.describe()).isTrue();
        }
    }

    @Test
    void failedRestoreVerificationAndStaleOrMismatchedBackupsBlockAdoption() throws Exception {
        String db = v0bDatabase("v0b_block");
        LogicalChecksum.DatabaseChecksum original = checksum(Server.PG17, db);
        Path dir = workDir("v0b-block");
        Backup backup = backupAndRestore(db, dir);

        // (a) The restored copy differs from the source: verification FAILS and adoption is blocked.
        try (Connection c = DisposablePostgres.admin(Server.PG17, backup.restoredDatabase()); Statement s = c.createStatement()) {
            s.execute("UPDATE document_chunks SET content = content || ' (corrupted in restore)' "
                    + "WHERE id = 'v0b_block-doc-1-chunk-2'");
        }
        Path failedManifest = dir.resolve("failed.manifest");
        CliResult failedVerification = verifyRestore(db, backup, failedManifest);
        assertThat(failedVerification.exitCode()).isEqualTo(RagDbCli.INVALID);
        assertThat(failedVerification.output()).contains("difference").contains("FAILED");
        assertThat(BackupManifest.read(failedManifest).passed()).isFalse();
        DisposablePostgres.bootstrap(db);
        CliResult blocked = adopt(db, backup.file(), failedManifest);
        assertThat(blocked.exitCode()).isEqualTo(RagDbCli.REFUSED);
        assertThat(blocked.output()).contains("restore verification did not pass");

        // (b) A PASSED manifest, but a backup file that does not match it.
        String goodRestore = DisposablePostgres.createDatabase(Server.PG17, "restored_ok");
        try (Connection c = DisposablePostgres.admin(Server.PG17, DisposablePostgres.adminDatabase(Server.PG17));
             Statement s = c.createStatement()) {
            s.execute("COPY (SELECT 1) TO PROGRAM 'pg_restore -U " + DisposablePostgres.adminUser(Server.PG17) + " -d "
                    + goodRestore + " --no-owner --no-acl --exit-on-error /tmp/" + db + ".dump'");
        }
        Path manifest = dir.resolve("passed.manifest");
        CliResult passed = verifyRestore(db, new Backup(backup.file(), goodRestore), manifest);
        assertThat(passed.exitCode()).as(passed.output()).isEqualTo(RagDbCli.OK);
        Path tampered = dir.resolve("tampered.dump");
        byte[] bytes = Files.readAllBytes(backup.file());
        bytes[bytes.length - 1] ^= 0x01;
        Files.write(tampered, bytes);
        CliResult mismatched = adopt(db, tampered, manifest);
        assertThat(mismatched.exitCode()).isEqualTo(RagDbCli.REFUSED);
        assertThat(mismatched.output()).contains("SHA-256 differs");

        // (c) The database changed after the verified backup.
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement()) {
            s.execute("UPDATE document_master SET total_chunks = total_chunks + 1 WHERE id = 'v0b_block-doc-0'");
        }
        CliResult stale = adopt(db, backup.file(), manifest);
        assertThat(stale.exitCode()).isEqualTo(RagDbCli.REFUSED);
        assertThat(stale.output()).contains("changed since the verified backup");

        // Nothing was adopted: no migration history, and the only data difference is the deliberate update.
        assertThat(historyPresent(Server.PG17, db)).isFalse();
        assertThat(checksum(Server.PG17, db).differences(original))
                .singleElement().asString().contains(SchemaContract.DOCUMENT_TABLE);
    }

    @Test
    void aV0bVariantWithANonEquivalentSecondaryIndexIsRefusedBeforeAnyChange() throws Exception {
        String db = v0bDatabase("v0b_badidx");
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement()) {
            s.execute("DROP INDEX chunks_document_id_idx");
            s.execute("CREATE INDEX chunks_document_id_idx ON document_chunks (document_id, chunk_index DESC)");
        }
        List<String> before = catalogSnapshot(Server.PG17, db);
        CliResult structure = DisposablePostgres.cliWithEnv(adminEnv(db), "conformance", "--mode", "structure");
        assertThat(structure.exitCode()).isEqualTo(RagDbCli.REFUSED);
        assertThat(structure.output()).contains(Code.INDEX_MISMATCH.name());
        assertThat(catalogSnapshot(Server.PG17, db)).isEqualTo(before);
        assertThat(historyPresent(Server.PG17, db)).isFalse();
    }
}
