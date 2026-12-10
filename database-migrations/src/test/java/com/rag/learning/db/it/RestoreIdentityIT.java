package com.rag.learning.db.it;

import com.rag.learning.db.cli.RagDbCli;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres.CliResult;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.db.verify.BackupManifest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * REV-B1-02: restore verification and adoption identify databases by server-side evidence (cluster
 * system identifier, database OID and a live same-cluster probe), not by JDBC URL text; they verify the
 * restored schema as well as the data, and tie the backup file to the source database. Disposable
 * fixtures and generated data only.
 */
class RestoreIdentityIT {

    private static final String OTHER_ROLE = "it_restore_identity_reader";
    private static final String OTHER_PASSWORD = DisposablePostgres.rolePassword(OTHER_ROLE);

    @BeforeAll
    static void requireServer() throws Exception {
        DisposablePostgres.require(Server.PG17);
        try (Connection c = DisposablePostgres.admin(Server.PG17, DisposablePostgres.adminDatabase(Server.PG17));
             Statement s = c.createStatement()) {
            s.execute("DROP ROLE IF EXISTS " + OTHER_ROLE);
            s.execute("CREATE ROLE " + OTHER_ROLE + " LOGIN PASSWORD '" + OTHER_PASSWORD + "'");
        }
    }

    @AfterAll
    static void drop() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
        try (Connection c = DisposablePostgres.admin(Server.PG17, DisposablePostgres.adminDatabase(Server.PG17));
             Statement s = c.createStatement()) {
            s.execute("DROP ROLE IF EXISTS " + OTHER_ROLE);
        }
    }

    private static CliResult verifyRestore(String db, String restoredUrl, String restoredUser, String restoredPassword,
                                           Path backupFile, Path manifest) {
        Map<String, String> env = new HashMap<>(LegacyAdoptionIT.adminEnv(db));
        env.put("RAG_RESTORED_DB_PASSWORD", restoredPassword);
        return DisposablePostgres.cliWithEnv(env, "verify-restore", "--restored-url", restoredUrl,
                "--restored-user", restoredUser, "--backup-file", backupFile.toString(), "--manifest", manifest.toString());
    }

    private static Path rewrite(Path manifest, Path target, String key, String value) throws Exception {
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(manifest)) {
            p.load(in);
        }
        p.setProperty(key, value);
        try (OutputStream out = Files.newOutputStream(target)) {
            p.store(out, "tampered by RestoreIdentityIT");
        }
        return target;
    }

    @Test
    void aRestoredUrlReachingTheSourceDatabaseIsRefusedWhateverItsRepresentation() throws Exception {
        String db = LegacyAdoptionIT.v0bDatabase("rid_same");
        Path dir = LegacyAdoptionIT.workDir("rid-same");
        LegacyAdoptionIT.Backup backup = LegacyAdoptionIT.backupAndRestore(db, dir);
        String host = DisposablePostgres.host(Server.PG17);
        int port = DisposablePostgres.port(Server.PG17);
        String admin = DisposablePostgres.adminUser(Server.PG17);
        String adminPassword = System.getenv("RAG_IT_ADMIN_PASSWORD");
        List<String[]> sameDatabase = List.of(
                new String[]{DisposablePostgres.url(Server.PG17, db) + "&ApplicationName=looks-different", admin, adminPassword},
                new String[]{"jdbc:postgresql://" + host + "/" + db, admin, adminPassword},
                new String[]{"jdbc:postgresql://" + host + ":" + port + "," + host + ":" + port + "/" + db
                        + "?targetServerType=any", admin, adminPassword},
                new String[]{"jdbc:postgresql://" + host + ":" + port + "/" + db + "?currentSchema=public&connectTimeout=7",
                        admin, adminPassword},
                new String[]{DisposablePostgres.url(Server.PG17, db), OTHER_ROLE, OTHER_PASSWORD});
        int n = 0;
        for (String[] variant : sameDatabase) {
            Path manifest = dir.resolve("same-" + n++ + ".manifest");
            CliResult refused = verifyRestore(db, variant[0], variant[1], variant[2], backup.file(), manifest);
            assertThat(refused.exitCode()).as(variant[0] + " as " + variant[1] + ": " + refused.output()).isEqualTo(RagDbCli.REFUSED);
            assertThat(refused.output()).contains("reaches the source database itself");
            assertThat(manifest).doesNotExist();
        }

        // The genuinely separate restore on the same server passes, and the manifest records the evidence.
        Path manifest = dir.resolve("separate.manifest");
        CliResult passed = LegacyAdoptionIT.verifyRestore(db, backup, manifest);
        assertThat(passed.exitCode()).as(passed.output()).isEqualTo(RagDbCli.OK);
        BackupManifest m = BackupManifest.read(manifest);
        assertThat(m.get("format")).isEqualTo(BackupManifest.FORMAT);
        assertThat(m.get("restored_same_cluster")).isEqualTo("true");
        assertThat(m.get("system_identifier")).matches("\\d+").isEqualTo(m.get("restored_system_identifier"));
        assertThat(m.get("database_oid")).matches("\\d+").isNotEqualTo(m.get("restored_database_oid"));
        assertThat(m.get("backup_archive_database")).isEqualTo(db);
        assertThat(m.get("schema_sha256")).isEqualTo(m.get("restored_schema_sha256"));
        assertThat(m.get("data_differences")).isEqualTo("0");
    }

    @Test
    void aRestoreWithIdenticalDataButADifferentSchemaFailsVerification() throws Exception {
        String db = LegacyAdoptionIT.v0bDatabase("rid_schema");
        Path dir = LegacyAdoptionIT.workDir("rid-schema");
        LegacyAdoptionIT.Backup backup = LegacyAdoptionIT.backupAndRestore(db, dir);
        try (Connection c = DisposablePostgres.admin(Server.PG17, backup.restoredDatabase()); Statement s = c.createStatement()) {
            s.execute("DROP INDEX chunks_document_id_idx");
            s.execute("ALTER TABLE document_master ALTER COLUMN total_chunks SET DEFAULT 1");
        }
        Path manifest = dir.resolve("schema.manifest");
        CliResult failed = LegacyAdoptionIT.verifyRestore(db, backup, manifest);
        assertThat(failed.exitCode()).as(failed.output()).isEqualTo(RagDbCli.INVALID);
        assertThat(failed.output()).contains("schema difference - idx document_chunks.chunks_document_id_idx")
                .contains("schema difference - col document_master.total_chunks").contains("FAILED");
        BackupManifest m = BackupManifest.read(manifest);
        assertThat(m.passed()).isFalse();
        assertThat(m.get("data_differences")).isEqualTo("0");
        assertThat(m.get("schema_differences")).isEqualTo("3"); // index removed; default line removed and added
    }

    @Test
    void theBackupFileMustBeACustomFormatArchiveOfTheSourceDatabase() throws Exception {
        String a = LegacyAdoptionIT.v0bDatabase("rid_art_a");
        String b = LegacyAdoptionIT.v0bDatabase("rid_art_b");
        Path dir = LegacyAdoptionIT.workDir("rid-artifact");
        LegacyAdoptionIT.Backup backupA = LegacyAdoptionIT.backupAndRestore(a, dir);
        LegacyAdoptionIT.Backup backupB = LegacyAdoptionIT.backupAndRestore(b, dir);

        Path wrongSource = dir.resolve("wrong-source.manifest");
        CliResult foreign = LegacyAdoptionIT.verifyRestore(a, new LegacyAdoptionIT.Backup(backupB.file(), backupA.restoredDatabase()),
                wrongSource);
        assertThat(foreign.exitCode()).as(foreign.output()).isEqualTo(RagDbCli.REFUSED);
        assertThat(foreign.output()).contains("archive was taken from database '" + b + "'");
        assertThat(wrongSource).doesNotExist();

        Path notADump = Files.writeString(dir.resolve("plain.sql"), "-- not a pg_dump custom archive\nSELECT 1;\n");
        CliResult plain = LegacyAdoptionIT.verifyRestore(a, new LegacyAdoptionIT.Backup(notADump, backupA.restoredDatabase()),
                dir.resolve("plain.manifest"));
        assertThat(plain.exitCode()).as(plain.output()).isEqualTo(RagDbCli.REFUSED);
        assertThat(plain.output()).contains("not a usable pg_dump -Fc archive");
    }

    @Test
    void adoptionRequiresACurrentManifestOfThisPhysicalDatabaseAndSchema() throws Exception {
        String db = LegacyAdoptionIT.v0bDatabase("rid_adopt");
        Path dir = LegacyAdoptionIT.workDir("rid-adopt");
        LegacyAdoptionIT.Backup backup = LegacyAdoptionIT.backupAndRestore(db, dir);
        Path manifest = dir.resolve("backup.manifest");
        assertThat(LegacyAdoptionIT.verifyRestore(db, backup, manifest).exitCode()).isEqualTo(RagDbCli.OK);
        DisposablePostgres.bootstrap(db);
        BackupManifest m = BackupManifest.read(manifest);

        Map<String, String> tampering = new java.util.LinkedHashMap<>();
        tampering.put("format", "advancedragstudio-backup-manifest-v1");
        tampering.put("database_oid", String.valueOf(Long.parseLong(m.get("database_oid")) + 1));
        tampering.put("system_identifier", "1");
        tampering.put("schema_sha256", "0".repeat(64));
        Map<String, String> expected = Map.of(
                "format", "expected " + BackupManifest.FORMAT,
                "database_oid", "another physical database",
                "system_identifier", "another physical database",
                "schema_sha256", "schema changed since the verified backup");
        for (Map.Entry<String, String> t : tampering.entrySet()) {
            Path tampered = rewrite(manifest, dir.resolve("tampered-" + t.getKey() + ".manifest"), t.getKey(), t.getValue());
            CliResult refused = LegacyAdoptionIT.adopt(db, backup.file(), tampered);
            assertThat(refused.exitCode()).as(t.getKey() + ": " + refused.output()).isEqualTo(RagDbCli.REFUSED);
            assertThat(refused.output()).contains(expected.get(t.getKey()));
        }
        assertThat(LegacyAdoptionIT.historyPresent(Server.PG17, db)).isFalse();

        CliResult adopted = LegacyAdoptionIT.adopt(db, backup.file(), manifest);
        assertThat(adopted.exitCode()).as(adopted.output()).isEqualTo(RagDbCli.OK);
        try (Connection c = DisposablePostgres.connect(db, SchemaContract.ROLE_READER)) {
            assertThat(c.isValid(5)).isTrue();
        }
    }
}
