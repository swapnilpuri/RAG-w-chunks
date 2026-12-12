package com.rag.learning.db.it;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.SplittableRandom;

import org.postgresql.util.PGobject;

/**
 * Deterministic synthetic documents, chunks and vectors for disposable databases (no real data, no
 * model provider). The same seed always produces the same rows and bit-identical vectors.
 */
public final class SyntheticCorpus {

    private SyntheticCorpus() {
    }

    /** A deterministic vector: gaussian components, scaled to a seed-dependent, non-unit norm. */
    public static float[] vector(long seed, int index, int dimensions) {
        SplittableRandom random = new SplittableRandom(seed * 1_000_003L + index);
        float[] v = new float[dimensions];
        double scale = 0.25 + 3.75 * random.nextDouble();
        for (int i = 0; i < dimensions; i++) {
            v[i] = (float) (nextGaussian(random) * scale / Math.sqrt(dimensions));
        }
        return v;
    }

    static double nextGaussian(SplittableRandom random) {
        double u1 = Math.max(random.nextDouble(), 1e-12);
        double u2 = random.nextDouble();
        return Math.sqrt(-2 * Math.log(u1)) * Math.cos(2 * Math.PI * u2);
    }

    public static String text(float[] v) {
        StringBuilder sb = new StringBuilder(v.length * 12).append('[');
        for (int i = 0; i < v.length; i++) {
            sb.append(i == 0 ? "" : ",").append(Float.toString(v[i]));
        }
        return sb.append(']').toString();
    }

    public static PGobject pg(String type, float[] v) throws SQLException {
        PGobject o = new PGobject();
        o.setType(type);
        o.setValue(text(v));
        return o;
    }

    /**
     * Inserts {@code documents} documents with {@code chunksPerDocument} chunks each, with metadata,
     * timestamps, a NULL embedding on every 7th chunk, and vectors of the given dimension.
     */
    public static void insert(Connection c, String prefix, int documents, int chunksPerDocument, int dimensions, long seed)
            throws SQLException {
        // From V4 on, a stored embedding must name its embedding profile; synthetic rows use the profile
        // that V4 gives every embedding stored before it, so they look exactly like pre-V4 rows.
        boolean profiled = hasProfileColumn(c);
        String profileColumn = profiled ? ", embedding_profile_key" : "";
        String profileValue = profiled
                ? ", CASE WHEN CAST(? AS boolean) THEN (SELECT content_key FROM rag_config_version "
                        + "WHERE kind = 'EMBEDDING' AND name = 'legacy-unversioned') END"
                : "";
        boolean autoCommit = c.getAutoCommit();
        c.setAutoCommit(false);
        try (PreparedStatement doc = c.prepareStatement(
                "INSERT INTO document_master (id, filename, file_type, total_chunks, metadata, ingested_at) "
                        + "VALUES (?, ?, ?, ?, CAST(? AS jsonb), TIMESTAMP '2026-01-02 03:04:05' + make_interval(secs => ?))");
             PreparedStatement chunk = c.prepareStatement(
                     "INSERT INTO document_chunks (id, document_id, chunk_index, content, embedding, token_count, metadata, created_at"
                             + profileColumn + ") "
                             + "VALUES (?, ?, ?, ?, ?, ?, CAST(? AS jsonb), TIMESTAMP '2026-01-02 03:04:05.123456' + make_interval(secs => ?)"
                             + profileValue + ")")) {
            int n = 0;
            for (int d = 0; d < documents; d++) {
                String docId = prefix + "-doc-" + d;
                doc.setString(1, docId);
                doc.setString(2, prefix + "/synthetic-" + d + (d % 3 == 0 ? ".pdf" : ".md"));
                doc.setString(3, d % 3 == 0 ? "pdf" : "md");
                doc.setInt(4, chunksPerDocument);
                doc.setString(5, d % 4 == 0 ? null : "{\"source\":\"synthetic\",\"doc\":" + d + ",\"quote\":\"it's \\\"x\\\"\"}");
                doc.setInt(6, d);
                doc.addBatch();
                for (int i = 0; i < chunksPerDocument; i++, n++) {
                    chunk.setString(1, docId + "-chunk-" + i);
                    chunk.setString(2, docId);
                    chunk.setInt(3, i);
                    chunk.setString(4, "Synthetic chunk " + i + " of document " + d + ", seed " + seed + ". Ünïcødé ✓ 'quoted'");
                    if (n % 7 == 6) {
                        chunk.setNull(5, Types.OTHER);
                    } else {
                        chunk.setObject(5, pg("vector", vector(seed, n, dimensions)));
                    }
                    if (n % 5 == 0) {
                        chunk.setNull(6, Types.INTEGER);
                    } else {
                        chunk.setInt(6, 100 + n);
                    }
                    chunk.setString(7, n % 3 == 0 ? null : "{\"chunk\":" + i + ",\"tags\":[\"a\",\"b\"]}");
                    chunk.setInt(8, n);
                    if (profiled) {
                        chunk.setBoolean(9, n % 7 != 6);
                    }
                    chunk.addBatch();
                }
            }
            doc.executeBatch();
            chunk.executeBatch();
            c.commit();
        } catch (SQLException e) {
            c.rollback();
            throw e;
        } finally {
            c.setAutoCommit(autoCommit);
        }
    }

    private static boolean hasProfileColumn(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT EXISTS (SELECT 1 FROM pg_attribute "
                + "WHERE attrelid = to_regclass('public.document_chunks') AND attname = 'embedding_profile_key' AND NOT attisdropped)");
             java.sql.ResultSet rs = ps.executeQuery()) {
            return rs.next() && rs.getBoolean(1);
        }
    }
}
