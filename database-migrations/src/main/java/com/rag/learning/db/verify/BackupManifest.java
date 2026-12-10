package com.rag.learning.db.verify;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/**
 * Evidence that a backup of a database was restored into a separate disposable database and verified
 * equal (M1.1-D, AC-M1.1-03). An explicit adoption requires a manifest with
 * {@code verification=PASSED} whose checksums still match the live database, and the backup file whose
 * SHA-256 the manifest records. Contains counts and digests only, never row content or credentials.
 */
public final class BackupManifest {

    public static final String PASSED = "PASSED";
    public static final String FAILED = "FAILED";
    /** Current format. v2 adds physical identity, schema fingerprints and the archive header (REV-B1-02). */
    public static final String FORMAT = "advancedragstudio-backup-manifest-v2";

    private final Map<String, String> values;

    private BackupManifest(Map<String, String> values) {
        this.values = values;
    }

    /**
     * Builds a manifest. Verification passes only if the restored copy is a different physical database
     * with the source's schema and data, and the backup archive was taken from the source database.
     */
    public static BackupManifest of(LogicalChecksum.DatabaseChecksum source, LogicalChecksum.DatabaseChecksum restored,
                                    DatabaseIdentity.Comparison identity, SchemaFingerprint sourceSchema,
                                    SchemaFingerprint restoredSchema, PgDumpArchive archive, Path backupFile)
            throws IOException {
        Map<String, String> v = new LinkedHashMap<>();
        v.put("format", FORMAT);
        v.put("created_at", Instant.now().toString());
        v.put("database", source.database());
        v.put("database_oid", String.valueOf(identity.source().databaseOid()));
        v.put("system_identifier", String.valueOf(identity.source().systemIdentifier()));
        v.put("server_version", identity.source().serverVersion());
        v.put("restored_database", restored.database());
        v.put("restored_database_oid", String.valueOf(identity.restored().databaseOid()));
        v.put("restored_system_identifier", String.valueOf(identity.restored().systemIdentifier()));
        v.put("restored_same_cluster", String.valueOf(identity.sameCluster()));
        v.put("backup_file", backupFile.getFileName().toString());
        v.put("backup_bytes", String.valueOf(Files.size(backupFile)));
        v.put("backup_sha256", sha256(backupFile));
        v.put("backup_archive_database", archive.database());
        v.put("backup_archive_version", archive.archiveVersion());
        v.put("backup_archive_created", archive.created().toString());
        v.put("backup_archive_server_version", String.valueOf(archive.serverVersion()));
        v.put("schema_sha256", sourceSchema.sha256());
        v.put("restored_schema_sha256", restoredSchema.sha256());
        source.asProperties().forEach(v::put);
        int dataDiffs = source.differences(restored).size();
        int schemaDiffs = sourceSchema.differences(restoredSchema).size();
        boolean passed = dataDiffs == 0 && schemaDiffs == 0 && !identity.samePhysicalDatabase()
                && archive.database().equals(source.database());
        v.put("data_differences", String.valueOf(dataDiffs));
        v.put("schema_differences", String.valueOf(schemaDiffs));
        v.put("differences", String.valueOf(dataDiffs + schemaDiffs));
        v.put("verification", passed ? PASSED : FAILED);
        return new BackupManifest(v);
    }

    public static BackupManifest read(Path file) throws IOException {
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            p.load(in);
        }
        Map<String, String> v = new LinkedHashMap<>();
        new TreeMap<>(p).forEach((k, val) -> v.put((String) k, (String) val));
        return new BackupManifest(v);
    }

    public void write(Path file) throws IOException {
        Properties p = new Properties();
        p.putAll(values);
        try (OutputStream out = Files.newOutputStream(file)) {
            p.store(out, "AdvancedRAGStudio verified backup manifest (counts and digests only)");
        }
    }

    public String get(String key) {
        return values.get(key);
    }

    public boolean passed() {
        return PASSED.equals(values.get("verification"));
    }

    public boolean currentFormat() {
        return FORMAT.equals(values.get("format"));
    }

    /** The recorded source checksums in {@link LogicalChecksum.DatabaseChecksum#asProperties()} form. */
    public Map<String, String> checksums() {
        Map<String, String> c = new LinkedHashMap<>();
        values.forEach((k, v) -> {
            if (k.startsWith("rows.") || k.startsWith("sha256.") || k.startsWith("embedded_rows.") || k.startsWith("vector_sha256.")) {
                c.put(k, v);
            }
        });
        return c;
    }

    public Map<String, String> values() {
        return Map.copyOf(values);
    }

    public static String sha256(Path file) throws IOException {
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new DigestInputStream(Files.newInputStream(file), sha)) {
                in.transferTo(OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(sha.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
