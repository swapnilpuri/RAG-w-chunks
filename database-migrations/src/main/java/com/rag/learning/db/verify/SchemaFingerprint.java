package com.rag.learning.db.verify;

import com.rag.learning.db.contract.SchemaContract;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Structural fingerprint of the two application tables (REV-B1-02): columns (type with dimension,
 * nullability, default, identity, generated), constraints and indexes (definition, valid, ready).
 * Ownership and privileges are deliberately excluded, because a restore with {@code --no-owner
 * --no-acl} and the administrator bootstrap change them without changing structure.
 *
 * <p>Used to prove that a restored copy has the source's schema (not only its rows), and that the
 * database being adopted still has the schema its verified backup recorded. Catalog reads only.
 */
public record SchemaFingerprint(List<String> lines, String sha256) {

    private static final String COLUMNS = "SELECT 'col ' || c.relname || '.' || a.attname || ' ' "
            + "|| format_type(a.atttypid, a.atttypmod) || ' notnull=' || a.attnotnull "
            + "|| ' default=' || coalesce(pg_get_expr(d.adbin, d.adrelid), '-') "
            + "|| ' identity=' || a.attidentity::text || ' generated=' || a.attgenerated::text "
            + "FROM pg_attribute a JOIN pg_class c ON c.oid = a.attrelid "
            + "LEFT JOIN pg_attrdef d ON d.adrelid = a.attrelid AND d.adnum = a.attnum "
            + "WHERE c.oid = to_regclass(?) AND a.attnum > 0 AND NOT a.attisdropped ORDER BY a.attnum";
    private static final String CONSTRAINTS = "SELECT 'con ' || c.relname || '.' || k.conname || ' ' "
            + "|| pg_get_constraintdef(k.oid) FROM pg_constraint k JOIN pg_class c ON c.oid = k.conrelid "
            + "WHERE c.oid = to_regclass(?) ORDER BY k.conname COLLATE \"C\"";
    private static final String INDEXES = "SELECT 'idx ' || c.relname || '.' || x.relname || ' ' "
            + "|| pg_get_indexdef(i.indexrelid) || ' valid=' || i.indisvalid || ' ready=' || i.indisready "
            + "FROM pg_index i JOIN pg_class x ON x.oid = i.indexrelid JOIN pg_class c ON c.oid = i.indrelid "
            + "WHERE c.oid = to_regclass(?) ORDER BY x.relname COLLATE \"C\"";

    public static SchemaFingerprint of(Connection connection) throws SQLException {
        List<String> lines = new ArrayList<>();
        for (String table : List.of(SchemaContract.DOCUMENT_TABLE, SchemaContract.CHUNK_TABLE)) {
            int before = lines.size();
            for (String sql : List.of(COLUMNS, CONSTRAINTS, INDEXES)) {
                try (PreparedStatement ps = connection.prepareStatement(sql)) {
                    ps.setString(1, "public." + table);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            lines.add(rs.getString(1));
                        }
                    }
                }
            }
            if (lines.size() == before) {
                lines.add("table " + table + " absent");
            }
        }
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            for (String line : lines) {
                sha.update(line.getBytes(StandardCharsets.UTF_8));
                sha.update((byte) '\n');
            }
            return new SchemaFingerprint(List.copyOf(lines), HexFormat.of().formatHex(sha.digest()));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Lines present in only one of the two fingerprints, prefixed with {@code -} (this) or {@code +} (other). */
    public List<String> differences(SchemaFingerprint other) {
        List<String> diffs = new ArrayList<>();
        lines.stream().filter(l -> !other.lines().contains(l)).forEach(l -> diffs.add("- " + l));
        other.lines().stream().filter(l -> !lines.contains(l)).forEach(l -> diffs.add("+ " + l));
        return diffs;
    }
}
