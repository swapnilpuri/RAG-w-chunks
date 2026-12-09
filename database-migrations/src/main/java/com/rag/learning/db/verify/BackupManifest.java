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

    private final Map<String, String> values;

    private BackupManifest(Map<String, String> values) {
        this.values = values;
    }

    /** Builds a manifest from a source and a restored checksum; verification passes only if they are equal. */
    public static BackupManifest of(LogicalChecksum.DatabaseChecksum source, LogicalChecksum.DatabaseChecksum restored,
                                    Path backupFile) throws IOException {
        Map<String, String> v = new LinkedHashMap<>();
        v.put("format", "advancedragstudio-backup-manifest-v1");
        v.put("created_at", Instant.now().toString());
        v.put("database", source.database());
        v.put("restored_database", restored.database());
        v.put("backup_file", backupFile.getFileName().toString());
        v.put("backup_bytes", String.valueOf(Files.size(backupFile)));
        v.put("backup_sha256", sha256(backupFile));
        source.asProperties().forEach(v::put);
        var diffs = source.differences(restored);
        v.put("verification", diffs.isEmpty() ? PASSED : FAILED);
        v.put("differences", String.valueOf(diffs.size()));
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
