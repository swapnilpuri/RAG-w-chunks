package com.rag.learning.db.contract;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * The versioned database schema contract shared by the migration module and both services
 * (M1.1-B HD-04, M1.1-C DEF-004).
 *
 * <p>This is the single authoritative source of the embedding dimension in Java code. It must agree
 * with the versioned migration {@code V1__baseline_document_schema.sql} ({@code vector(3072)}), which is
 * an intentional, immutable schema definition, and both services verify it against the live database
 * catalog at startup. Application configuration does not redefine it.
 */
public final class SchemaContract {

    /** Stored embedding dimension of {@code document_chunks.embedding} ({@code vector(3072)}). */
    public static final int EMBEDDING_DIMENSIONS = 3072;

    public static final String SCHEMA = "public";
    public static final String DOCUMENT_TABLE = "document_master";
    public static final String CHUNK_TABLE = "document_chunks";
    /** Ingestion job records (V3, Batch 2B, DEF-012). */
    public static final String JOB_TABLE = "ingestion_job";

    /** Document lifecycle (V3, DEF-008): only READY documents are visible to retrieval. */
    public static final String DOCUMENT_STATUS_PENDING = "PENDING";
    public static final String DOCUMENT_STATUS_READY = "READY";
    public static final String EMBEDDING_COLUMN = "embedding";

    /** The halfvec cosine HNSW expression index created by V2 (HD-01). */
    public static final String ANN_INDEX = "document_chunks_embedding_halfvec_cosine_idx";
    public static final String ANN_INDEX_DEFINITION =
            "CREATE INDEX " + ANN_INDEX + " ON public.document_chunks USING hnsw "
                    + "(((embedding)::halfvec(" + EMBEDDING_DIMENSIONS + ")) halfvec_cosine_ops) "
                    + "WITH (m='16', ef_construction='64')";

    /** Flyway history table and the read-only status view the services may read (V1.2). */
    public static final String HISTORY_TABLE = "flyway_schema_history";
    public static final String STATUS_VIEW = "rag_schema_migration_status";

    /** Classpath location of the versioned migrations (deliberately not Spring Boot's default). */
    public static final String MIGRATION_LOCATION = "db/rag-migrations";
    public static final String BOOTSTRAP_SCRIPT = "db/rag-bootstrap/bootstrap.sql";

    /** Identity marker written by the bootstrap; mutating migration commands require it. */
    public static final String DATABASE_MARKER = "advancedragstudio:managed-database:v1";

    public static final String ROLE_SCHEMA_OWNER = "rag_schema_owner";
    public static final String ROLE_MIGRATOR = "rag_migrator";
    public static final String ROLE_INGEST = "rag_ingest";
    public static final String ROLE_READER = "rag_reader";
    public static final List<String> ROLES = List.of(ROLE_SCHEMA_OWNER, ROLE_MIGRATOR, ROLE_INGEST, ROLE_READER);

    /** Database names that mutating commands and the bootstrap always refuse (ND-3, legacy protection). */
    public static final List<String> PROTECTED_DATABASE_NAMES = List.of("rag_db", "postgres", "template0", "template1");

    /** Minimum pgvector version (HD-01: halfvec HNSW and iterative scans). */
    public static final int[] MIN_PGVECTOR_VERSION = {0, 8, 0};

    /** Version baselined by an explicit adoption of a V1-conformant existing database. */
    public static final String ADOPTION_BASELINE_VERSION = "1";

    private static final Map<String, Integer> MIGRATION_MANIFEST = loadManifest();

    private SchemaContract() {
    }

    /**
     * The applied migrations a ready schema must show, in order: version to Flyway checksum. Recorded
     * in {@code db/rag-migrations-manifest.properties} and verified against Flyway by the migration
     * module's tests, so the services can detect a modified or unexpected history without Flyway.
     */
    public static Map<String, Integer> migrationManifest() {
        return MIGRATION_MANIFEST;
    }

    /** The highest migration version of this build. */
    public static String latestVersion() {
        String last = null;
        for (String v : MIGRATION_MANIFEST.keySet()) {
            last = v;
        }
        return last;
    }

    private static Map<String, Integer> loadManifest() {
        Properties p = new Properties();
        try (InputStream in = SchemaContract.class.getClassLoader()
                .getResourceAsStream("db/rag-migrations-manifest.properties")) {
            if (in == null) {
                throw new IllegalStateException("db/rag-migrations-manifest.properties is missing from the classpath");
            }
            p.load(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String order = p.getProperty("versions");
        if (order == null || order.isBlank()) {
            throw new IllegalStateException("migration manifest has no 'versions' entry");
        }
        Map<String, Integer> manifest = new LinkedHashMap<>();
        for (String version : order.split(",")) {
            String v = version.trim();
            String checksum = p.getProperty("checksum." + v);
            if (checksum == null) {
                throw new IllegalStateException("migration manifest has no checksum for version " + v);
            }
            manifest.put(v, Integer.valueOf(checksum.trim()));
        }
        return Collections.unmodifiableMap(manifest);
    }
}
