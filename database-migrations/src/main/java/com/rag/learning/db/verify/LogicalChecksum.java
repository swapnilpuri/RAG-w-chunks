package com.rag.learning.db.verify;

import com.rag.learning.db.contract.SchemaContract;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Deterministic logical content checksums of the application tables (M1.1-D, AC-M1.1-03).
 *
 * <p>For each table, every row is rendered as the comma-separated {@code quote_nullable(column::text)}
 * of ALL its columns in catalog order (so identifiers, metadata, content, timestamps and full-precision
 * vectors are all covered, and SQL NULL is distinguishable from the text {@code 'NULL'}), rows are
 * ordered by {@code id COLLATE "C"}, and the SHA-256 of the newline-joined rows is computed in Java.
 * Rendering is pinned to {@code DateStyle=ISO, YMD} and {@code TimeZone=UTC}. pgvector prints each
 * float in its shortest round-trip form, so equal vector text means bit-identical stored vectors.
 * A separate vector checksum covers only {@code (id, embedding)}.
 *
 * <p>Works on any table shape (also the 768-dimensional legacy fixture), reads inside a read-only
 * transaction, and never logs row content.
 *
 * <p><b>Columns added by later additive migrations (Batch 2B, V3).</b> A column listed in
 * {@link #ADDITIVE_COLUMNS} is rendered only when its value differs from the value that represents a row
 * written before that column existed ({@code content_hash} NULL, {@code status} READY), and then as a
 * {@code ,name='value'} suffix that cannot be confused with the comma-separated quoted values. A row that
 * an additive migration only extended therefore keeps its checksum (so adoption and recovery can prove
 * that existing data is unchanged across V3), while every non-neutral value, such as a stored hash or a
 * PENDING document, is still covered. V4 and V5 extend the same rule to provenance labels, source
 * spans and the knowledge-base assignment.
 */
public final class LogicalChecksum {

    /**
     * Columns added by additive migrations after V1, per table: column name to the SQL predicate that is
     * true when the column holds its neutral value (the value every pre-existing row receives).
     */
    static final String DEFAULT_KNOWLEDGE_BASE = "kb-default";
    static final String LEGACY_PROFILE_PREFIX = "embedding:legacy-unversioned:";

    static final Map<String, Map<String, String>> ADDITIVE_COLUMNS = Map.of(
            SchemaContract.DOCUMENT_TABLE, Map.of(
                    "content_hash", "%s IS NULL",
                    "status", "%s::text IS NOT DISTINCT FROM '" + SchemaContract.DOCUMENT_STATUS_READY + "'",
                    // V5: every pre-existing document is assigned to the default knowledge base.
                    "kb_id", "%s::text IS NOT DISTINCT FROM '" + DEFAULT_KNOWLEDGE_BASE + "'"),
            SchemaContract.CHUNK_TABLE, Map.of(
                    // V4: pre-existing embeddings are labelled with the legacy-unversioned profile; rows
                    // without an embedding stay unlabelled. Source spans of pre-existing chunks are unknown.
                    "embedding_profile_key", "(%1$s IS NULL OR %1$s IN (SELECT content_key FROM rag_config_version "
                            + "WHERE kind = 'EMBEDDING' AND starts_with(id, '" + LEGACY_PROFILE_PREFIX + "')))",
                    "source_start", "%s IS NULL",
                    "source_end", "%s IS NULL",
                    "kb_id", "%s::text IS NOT DISTINCT FROM '" + DEFAULT_KNOWLEDGE_BASE + "'"));

    public record TableChecksum(String table, long rows, String sha256, long embeddedRows, String vectorSha256) {
    }

    public record DatabaseChecksum(String database, Map<String, TableChecksum> tables) {

        /** Flat key/value form used in backup manifests and evidence. */
        public Map<String, String> asProperties() {
            Map<String, String> p = new LinkedHashMap<>();
            tables.values().forEach(t -> {
                p.put("rows." + t.table(), String.valueOf(t.rows()));
                p.put("sha256." + t.table(), t.sha256());
                if (t.vectorSha256() != null) {
                    p.put("embedded_rows." + t.table(), String.valueOf(t.embeddedRows()));
                    p.put("vector_sha256." + t.table(), t.vectorSha256());
                }
            });
            return p;
        }

        /** Differences to another checksum, as human-readable lines (empty when equal). */
        public List<String> differences(DatabaseChecksum other) {
            List<String> diffs = new ArrayList<>();
            Map<String, String> a = asProperties();
            Map<String, String> b = other.asProperties();
            for (String key : a.keySet()) {
                if (!a.get(key).equals(b.get(key))) {
                    diffs.add(key + ": " + a.get(key) + " != " + b.get(key));
                }
            }
            for (String key : b.keySet()) {
                if (!a.containsKey(key)) {
                    diffs.add(key + ": missing in " + database);
                }
            }
            return diffs;
        }
    }

    private LogicalChecksum() {
    }

    public static DatabaseChecksum compute(Connection connection) throws SQLException {
        boolean autoCommit = connection.getAutoCommit();
        boolean readOnly = connection.isReadOnly();
        connection.setAutoCommit(false);
        try {
            try (Statement s = connection.createStatement()) {
                s.execute("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ, READ ONLY");
            }
            DatabaseChecksum checksum = computeInCurrentTransaction(connection);
            connection.commit();
            return checksum;
        } catch (SQLException | RuntimeException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(autoCommit);
            connection.setReadOnly(readOnly);
        }
    }

    /**
     * Computes the checksum inside the caller's open transaction (autocommit off), without committing
     * it: used by {@code adopt}, which verifies the backup while it holds write-blocking table locks in
     * that transaction. The rendering settings are transaction-local.
     */
    public static DatabaseChecksum computeInCurrentTransaction(Connection connection) throws SQLException {
        if (connection.getAutoCommit()) {
            throw new IllegalStateException("computeInCurrentTransaction needs an open transaction (autocommit off)");
        }
        try (Statement s = connection.createStatement()) {
            s.execute("SELECT set_config('DateStyle', 'ISO, YMD', true), set_config('TimeZone', 'UTC', true), "
                    + "set_config('IntervalStyle', 'postgres', true), set_config('extra_float_digits', '1', true)");
        }
        String database;
        try (Statement s = connection.createStatement(); ResultSet rs = s.executeQuery("SELECT current_database()")) {
            rs.next();
            database = rs.getString(1);
        }
        Map<String, TableChecksum> tables = new LinkedHashMap<>();
        for (String table : List.of(SchemaContract.DOCUMENT_TABLE, SchemaContract.CHUNK_TABLE)) {
            tables.put(table, table(connection, table));
        }
        return new DatabaseChecksum(database, tables);
    }

    private static TableChecksum table(Connection connection, String table) throws SQLException {
        List<String> columns = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT attname FROM pg_attribute WHERE attrelid = to_regclass(?) AND attnum > 0 "
                        + "AND NOT attisdropped ORDER BY attnum")) {
            ps.setString(1, "public." + table);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    columns.add(rs.getString(1));
                }
            }
        }
        if (columns.isEmpty()) {
            throw new SQLException("table public." + table + " does not exist");
        }
        StringBuilder row = new StringBuilder();
        Map<String, String> additive = ADDITIVE_COLUMNS.getOrDefault(table, Map.of());
        for (String column : columns) {
            if (!additive.containsKey(column)) {
                row.append(row.isEmpty() ? "" : " || ',' || ")
                        .append("quote_nullable(").append(quoteIdent(column)).append("::text)");
            }
        }
        for (String column : columns) {
            String neutral = additive.get(column);
            if (neutral != null) {
                row.append(" || CASE WHEN ").append(String.format(neutral, quoteIdent(column)))
                        .append(" THEN '' ELSE ',").append(column).append("=' || quote_nullable(")
                        .append(quoteIdent(column)).append("::text) END");
            }
        }
        String order = " ORDER BY " + quoteIdent("id") + " COLLATE \"C\"";
        String all = digest(connection, "SELECT " + row + " FROM public." + quoteIdent(table) + order);
        long rows = count(connection, "SELECT count(*) FROM public." + quoteIdent(table));
        String vectorDigest = null;
        long embedded = 0;
        if (columns.contains(SchemaContract.EMBEDDING_COLUMN)) {
            vectorDigest = digest(connection, "SELECT quote_nullable(id::text) || ',' || quote_nullable(embedding::text) FROM public."
                    + quoteIdent(table) + order);
            embedded = count(connection, "SELECT count(embedding) FROM public." + quoteIdent(table));
        }
        return new TableChecksum(table, rows, all, embedded, vectorDigest);
    }

    private static String digest(Connection connection, String sql) throws SQLException {
        MessageDigest sha;
        try {
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setFetchSize(500);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    sha.update(rs.getString(1).getBytes(StandardCharsets.UTF_8));
                    sha.update((byte) '\n');
                }
            }
        }
        return HexFormat.of().formatHex(sha.digest());
    }

    private static long count(Connection connection, String sql) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static String quoteIdent(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }
}
