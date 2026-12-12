package com.rag.learning.db.conformance;

import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.conformance.ConformanceIssue.Code;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Read-only verification of the live PostgreSQL catalog against the schema contract (M1.1-B HD-04,
 * M1.1-D AC-M1.1-03).
 *
 * <p>Flyway history alone cannot prove that the catalog matches the migrations (a table may have been
 * altered by hand, an index may be invalid after an interrupted concurrent build, or a database may
 * have no history at all). This checker inspects the catalog itself: server and extension versions,
 * tables, columns, types and dimensions, nullability, defaults, constraints (including the cascading
 * foreign key), indexes (exact definition, operator class, expression, {@code indisvalid},
 * {@code indisready}), unexpected relations, roles, memberships, ownership, PUBLIC privileges,
 * runtime privileges and the migration history.
 *
 * <p>It only issues SELECT statements against catalog views and functions; it never reads row data.
 */
public final class SchemaConformanceChecker {

    record ColumnSpec(String type, boolean notNull, String defaultExpr) {
    }

    record ObjectSpec(String name, String definition) {
    }

    private static final String DIM = String.valueOf(SchemaContract.EMBEDDING_DIMENSIONS);
    private static final String UUID_DEFAULT = "(gen_random_uuid())::text";

    static final Map<String, Map<String, ColumnSpec>> COLUMNS = Map.of(
            SchemaContract.DOCUMENT_TABLE, ordered(
                    "id", new ColumnSpec("text", true, UUID_DEFAULT),
                    "filename", new ColumnSpec("character varying(500)", true, null),
                    "file_type", new ColumnSpec("character varying(10)", true, null),
                    "total_chunks", new ColumnSpec("integer", true, "0"),
                    "metadata", new ColumnSpec("jsonb", false, null),
                    "ingested_at", new ColumnSpec("timestamp without time zone", false, "CURRENT_TIMESTAMP")),
            SchemaContract.CHUNK_TABLE, ordered(
                    "id", new ColumnSpec("text", true, UUID_DEFAULT),
                    "document_id", new ColumnSpec("text", true, null),
                    "chunk_index", new ColumnSpec("integer", true, null),
                    "content", new ColumnSpec("text", true, null),
                    "embedding", new ColumnSpec("vector(" + DIM + ")", false, null),
                    "token_count", new ColumnSpec("integer", false, null),
                    "metadata", new ColumnSpec("jsonb", false, null),
                    "created_at", new ColumnSpec("timestamp without time zone", false, "CURRENT_TIMESTAMP")));

    static final Map<String, List<ObjectSpec>> CONSTRAINTS = Map.of(
            SchemaContract.DOCUMENT_TABLE, List.of(
                    new ObjectSpec("document_master_pkey", "PRIMARY KEY (id)"),
                    new ObjectSpec("document_master_filename_key", "UNIQUE (filename)")),
            SchemaContract.CHUNK_TABLE, List.of(
                    new ObjectSpec("document_chunks_pkey", "PRIMARY KEY (id)"),
                    new ObjectSpec("fk_document",
                            "FOREIGN KEY (document_id) REFERENCES document_master(id) ON DELETE CASCADE"),
                    new ObjectSpec("document_chunks_document_id_chunk_index_key", "UNIQUE (document_id, chunk_index)")));

    /** Indexes that back constraints (part of V1). */
    static final Map<String, List<ObjectSpec>> CONSTRAINT_INDEXES = Map.of(
            SchemaContract.DOCUMENT_TABLE, List.of(
                    new ObjectSpec("document_master_pkey",
                            "CREATE UNIQUE INDEX document_master_pkey ON public.document_master USING btree (id)"),
                    new ObjectSpec("document_master_filename_key",
                            "CREATE UNIQUE INDEX document_master_filename_key ON public.document_master USING btree (filename)")),
            SchemaContract.CHUNK_TABLE, List.of(
                    new ObjectSpec("document_chunks_pkey",
                            "CREATE UNIQUE INDEX document_chunks_pkey ON public.document_chunks USING btree (id)"),
                    new ObjectSpec("document_chunks_document_id_chunk_index_key",
                            "CREATE UNIQUE INDEX document_chunks_document_id_chunk_index_key ON public.document_chunks USING btree (document_id, chunk_index)")));

    /** Secondary indexes (V1.1). */
    static final Map<String, List<ObjectSpec>> SECONDARY_INDEXES = Map.of(
            SchemaContract.DOCUMENT_TABLE, List.of(
                    new ObjectSpec("document_master_filename_idx",
                            "CREATE INDEX document_master_filename_idx ON public.document_master USING btree (filename)")),
            SchemaContract.CHUNK_TABLE, List.of(
                    new ObjectSpec("chunks_document_id_idx",
                            "CREATE INDEX chunks_document_id_idx ON public.document_chunks USING btree (document_id)")));

    static final ObjectSpec ANN_INDEX = new ObjectSpec(SchemaContract.ANN_INDEX, SchemaContract.ANN_INDEX_DEFINITION);

    // ------------------------------------------------------------------ V3 (Batch 2B, HD-05)
    // The adoption modes check the V1 structure of a database without history (above); FULL checks the
    // latest schema of this build, which V3 changes as follows.

    /** Columns V3 adds to document_master. */
    static final Map<String, ColumnSpec> V3_DOCUMENT_COLUMNS = ordered(
            "content_hash", new ColumnSpec("character varying(64)", false, null),
            "status", new ColumnSpec("character varying(20)", true, "'READY'::character varying"));

    /** document_master constraints after V3 (UNIQUE(filename) of V1 is dropped by V3). */
    static final List<ObjectSpec> V3_DOCUMENT_CONSTRAINTS = List.of(
            new ObjectSpec("document_master_pkey", "PRIMARY KEY (id)"),
            new ObjectSpec("document_master_status_check",
                    "CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'READY'::character varying])::text[])))"),
            new ObjectSpec("document_master_content_hash_check",
                    "CHECK (((content_hash)::text ~ '^[0-9a-f]{64}$'::text))"),
            new ObjectSpec("document_master_ready_has_chunks",
                    "CHECK ((((status)::text <> 'READY'::text) OR (content_hash IS NULL) OR (total_chunks > 0)))"));

    static final List<ObjectSpec> V3_DOCUMENT_CONSTRAINT_INDEXES = List.of(
            new ObjectSpec("document_master_pkey",
                    "CREATE UNIQUE INDEX document_master_pkey ON public.document_master USING btree (id)"));

    static final List<ObjectSpec> V3_DOCUMENT_SECONDARY_INDEXES = List.of(
            new ObjectSpec("document_master_filename_idx",
                    "CREATE INDEX document_master_filename_idx ON public.document_master USING btree (filename)"),
            new ObjectSpec("document_master_content_hash_key",
                    "CREATE UNIQUE INDEX document_master_content_hash_key ON public.document_master USING btree (content_hash) "
                            + "WHERE (content_hash IS NOT NULL)"));

    static final Map<String, ColumnSpec> JOB_COLUMNS = ordered(
            "id", new ColumnSpec("text", true, UUID_DEFAULT),
            "correlation_id", new ColumnSpec("character varying(64)", true, null),
            "filename", new ColumnSpec("character varying(500)", true, null),
            "file_type", new ColumnSpec("character varying(10)", true, null),
            "content_hash", new ColumnSpec("character varying(64)", false, null),
            "document_id", new ColumnSpec("text", false, null),
            "status", new ColumnSpec("character varying(20)", true, null),
            "failure_class", new ColumnSpec("character varying(40)", false, null),
            "retryable", new ColumnSpec("boolean", false, null),
            "failure_message", new ColumnSpec("character varying(500)", false, null),
            "attempt", new ColumnSpec("integer", true, "1"),
            "chunk_count", new ColumnSpec("integer", false, null),
            "started_at", new ColumnSpec("timestamp with time zone", true, "CURRENT_TIMESTAMP"),
            "finished_at", new ColumnSpec("timestamp with time zone", false, null));

    static final List<ObjectSpec> JOB_CONSTRAINTS = List.of(
            new ObjectSpec("ingestion_job_pkey", "PRIMARY KEY (id)"),
            new ObjectSpec("ingestion_job_status_check",
                    "CHECK (((status)::text = ANY ((ARRAY['RUNNING'::character varying, 'SUCCEEDED'::character varying, "
                            + "'SKIPPED_DUPLICATE'::character varying, 'FAILED'::character varying])::text[])))"),
            new ObjectSpec("ingestion_job_failure_check",
                    "CHECK ((((status)::text = 'FAILED'::text) = ((failure_class IS NOT NULL) AND (retryable IS NOT NULL))))"),
            new ObjectSpec("ingestion_job_finished_check",
                    "CHECK ((((status)::text = 'RUNNING'::text) = (finished_at IS NULL)))"),
            new ObjectSpec("ingestion_job_attempt_check", "CHECK ((attempt >= 1))"),
            new ObjectSpec("ingestion_job_content_hash_check",
                    "CHECK (((content_hash)::text ~ '^[0-9a-f]{64}$'::text))"));

    static final List<ObjectSpec> JOB_CONSTRAINT_INDEXES = List.of(
            new ObjectSpec("ingestion_job_pkey",
                    "CREATE UNIQUE INDEX ingestion_job_pkey ON public.ingestion_job USING btree (id)"));

    static final List<ObjectSpec> JOB_SECONDARY_INDEXES = List.of(
            new ObjectSpec("ingestion_job_content_hash_idx",
                    "CREATE INDEX ingestion_job_content_hash_idx ON public.ingestion_job USING btree (content_hash)"),
            new ObjectSpec("ingestion_job_filename_idx",
                    "CREATE INDEX ingestion_job_filename_idx ON public.ingestion_job USING btree (filename)"));

    // ------------------------------------------------------------------ V4 and V5 (M2/M3, ADR-0005..0009)
    // V4 adds provenance and source-span columns to document_chunks; V5 adds the knowledge-base column to
    // both V1 tables. The platform tables of V4 and V5 are specified in PlatformSchema.

    static final String KB_DEFAULT = "'kb-default'::character varying";

    /** Columns V5 adds to document_master (after the V3 columns). */
    static final Map<String, ColumnSpec> V5_DOCUMENT_COLUMNS = ordered(
            "kb_id", new ColumnSpec("character varying(64)", true, KB_DEFAULT));

    /** Columns V4 and V5 add to document_chunks, in catalog order. */
    static final Map<String, ColumnSpec> V4_V5_CHUNK_COLUMNS = ordered(
            "embedding_profile_key", new ColumnSpec("bigint", false, null),
            "source_start", new ColumnSpec("bigint", false, null),
            "source_end", new ColumnSpec("bigint", false, null),
            "kb_id", new ColumnSpec("character varying(64)", true, KB_DEFAULT));

    static final List<ObjectSpec> V5_DOCUMENT_EXTRA_CONSTRAINTS = List.of(
            new ObjectSpec("document_master_kb_fkey", "FOREIGN KEY (kb_id) REFERENCES knowledge_base(id)"),
            new ObjectSpec("document_master_id_kb_key", "UNIQUE (id, kb_id)"));

    static final List<ObjectSpec> V4_V5_CHUNK_EXTRA_CONSTRAINTS = List.of(
            new ObjectSpec("document_chunks_embedding_profile_fkey",
                    "FOREIGN KEY (embedding_profile_key) REFERENCES rag_config_version(content_key)"),
            new ObjectSpec("document_chunks_embedding_profile_check",
                    "CHECK (((embedding IS NULL) OR (embedding_profile_key IS NOT NULL)))"),
            new ObjectSpec("document_chunks_source_span_check",
                    "CHECK ((((source_start IS NULL) = (source_end IS NULL)) AND ((source_start IS NULL) OR ((source_start >= 0) AND (source_end > source_start)))))"),
            new ObjectSpec("document_chunks_document_kb_fkey",
                    "FOREIGN KEY (document_id, kb_id) REFERENCES document_master(id, kb_id) ON UPDATE CASCADE ON DELETE CASCADE"));

    static final List<ObjectSpec> V5_DOCUMENT_EXTRA_CONSTRAINT_INDEXES = List.of(
            new ObjectSpec("document_master_id_kb_key",
                    "CREATE UNIQUE INDEX document_master_id_kb_key ON public.document_master USING btree (id, kb_id)"));

    static final List<ObjectSpec> V5_DOCUMENT_EXTRA_SECONDARY_INDEXES = List.of(
            new ObjectSpec("document_master_kb_idx",
                    "CREATE INDEX document_master_kb_idx ON public.document_master USING btree (kb_id)"));

    static final List<ObjectSpec> V5_CHUNK_EXTRA_SECONDARY_INDEXES = List.of(
            new ObjectSpec("document_chunks_kb_idx",
                    "CREATE INDEX document_chunks_kb_idx ON public.document_chunks USING btree (kb_id)"));

    /** The trace-retention function of V4: SECURITY DEFINER, executable by the query service only. */
    static final String PURGE_FUNCTION = "rag_purge_traces(interval)";

    private final Connection connection;
    private final ConformanceMode mode;
    private final List<ConformanceIssue> issues = new ArrayList<>();
    private final Map<String, String> facts = new LinkedHashMap<>();

    private SchemaConformanceChecker(Connection connection, ConformanceMode mode) {
        this.connection = connection;
        this.mode = mode;
    }

    /** Runs the check on the connection's current database. Read-only. */
    public static ConformanceReport check(Connection connection, ConformanceMode mode) throws SQLException {
        SchemaConformanceChecker checker = new SchemaConformanceChecker(connection, mode);
        checker.run();
        return new ConformanceReport(mode, Map.copyOf(checker.facts), List.copyOf(checker.issues));
    }

    private void run() throws SQLException {
        facts.put("database", single("SELECT current_database()"));
        facts.put("current_user", single("SELECT current_user"));
        String serverVersion = single("SELECT current_setting('server_version')");
        facts.put("server_version", serverVersion);
        boolean supportedServer = Integer.parseInt(single("SELECT current_setting('server_version_num')")) >= 170000;
        if (!supportedServer) {
            issue(Code.SERVER_VERSION_UNSUPPORTED, "server", "PostgreSQL 17 or newer (approved baseline)", serverVersion);
        }
        checkExtension();
        Set<String> present = checkTables();
        // The two V1 tables are checked together (as before V3); the V3 job table is checked whenever it
        // exists, so a database stopped before V3 (for example after an interrupted V2) still gets its V1
        // tables, constraints and indexes verified and reported.
        boolean tablesPresent = present.containsAll(List.of(SchemaContract.DOCUMENT_TABLE, SchemaContract.CHUNK_TABLE));
        for (String table : applicationTables()) {
            if (isV1Table(table) ? tablesPresent : present.contains(table)) {
                checkColumns(table);
                checkConstraints(table);
                checkIndexes(table);
            }
        }
        boolean historyPresent = exists("SELECT to_regclass('public." + SchemaContract.HISTORY_TABLE + "') IS NOT NULL");
        facts.put("history_table_present", String.valueOf(historyPresent));
        if (mode == ConformanceMode.FULL) {
            if (historyPresent) {
                checkHistory();
            } else {
                issue(Code.HISTORY_MISSING, SchemaContract.HISTORY_TABLE, "present (migrated database)", "absent");
            }
        } else if (historyPresent) {
            issue(Code.HISTORY_PRESENT, SchemaContract.HISTORY_TABLE,
                    "absent (adoption applies only to databases without migration history)", "present");
        }
        if (mode == ConformanceMode.FULL) {
            checkPurgeFunction();
        }
        if (supportedServer) {
            checkRolesAndPrivileges(tablesPresent);
        } else {
            // Role catalogs differ before PostgreSQL 16 (pg_auth_members options); the database is already
            // non-conforming, so the role and privilege model is not evaluated there.
            facts.put("roles_and_privileges", "not evaluated: unsupported server version");
        }
    }

    // ------------------------------------------------------------------ extension and relations

    private void checkExtension() throws SQLException {
        String version = singleOrNull("SELECT extversion FROM pg_extension WHERE extname = 'vector'");
        facts.put("pgvector_version", String.valueOf(version));
        if (version == null) {
            issue(Code.EXTENSION_MISSING, "extension vector", "installed", "not installed");
        } else if (!atLeast(version, SchemaContract.MIN_PGVECTOR_VERSION)) {
            issue(Code.EXTENSION_VERSION_UNSUPPORTED, "extension vector", ">= 0.8.0 (halfvec HNSW, HD-01)", version);
        }
    }

    /** Reports missing and unexpected relations; returns the application tables that are present. */
    private Set<String> checkTables() throws SQLException {
        Set<String> allowedNonIndex = new HashSet<>(applicationTables());
        if (mode == ConformanceMode.FULL) {
            allowedNonIndex.add(SchemaContract.HISTORY_TABLE);
            allowedNonIndex.add(SchemaContract.STATUS_VIEW);
        }
        Map<String, String> relations = new LinkedHashMap<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT c.relname, c.relkind::text FROM pg_class c "
                        + "WHERE c.relnamespace = 'public'::regnamespace AND c.relkind NOT IN ('i', 'I') "
                        + "ORDER BY c.relname")) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    relations.put(rs.getString(1), rs.getString(2));
                }
            }
        }
        Set<String> present = new HashSet<>();
        for (String table : applicationTables()) {
            String kind = relations.get(table);
            if (kind == null) {
                issue(Code.TABLE_MISSING, "table " + table, "ordinary table", "absent");
            } else if (!"r".equals(kind)) {
                issue(Code.TABLE_MISSING, "table " + table, "ordinary table (relkind r)", "relkind " + kind);
            } else {
                present.add(table);
            }
        }
        if (mode == ConformanceMode.FULL && "v".equals(relations.get(SchemaContract.STATUS_VIEW)) == false) {
            issue(Code.TABLE_MISSING, "view " + SchemaContract.STATUS_VIEW, "view (V1.2)",
                    String.valueOf(relations.get(SchemaContract.STATUS_VIEW)));
        }
        for (Map.Entry<String, String> e : relations.entrySet()) {
            if (!allowedNonIndex.contains(e.getKey())
                    && !(mode != ConformanceMode.FULL && SchemaContract.HISTORY_TABLE.equals(e.getKey()))) {
                issue(Code.UNEXPECTED_RELATION, "relation public." + e.getKey(), "absent", "relkind " + e.getValue());
            }
        }
        return present;
    }

    // ------------------------------------------------------------------ columns

    private void checkColumns(String table) throws SQLException {
        Map<String, ColumnSpec> expected = expectedColumns(table);
        Map<String, ColumnSpec> actual = new LinkedHashMap<>();
        Map<String, String> generatedOrIdentity = new HashMap<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT a.attname, format_type(a.atttypid, a.atttypmod), a.attnotnull, "
                        + "pg_get_expr(d.adbin, d.adrelid), a.attidentity::text, a.attgenerated::text "
                        + "FROM pg_attribute a LEFT JOIN pg_attrdef d ON d.adrelid = a.attrelid AND d.adnum = a.attnum "
                        + "WHERE a.attrelid = to_regclass(?) AND a.attnum > 0 AND NOT a.attisdropped ORDER BY a.attnum")) {
            ps.setString(1, "public." + table);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    actual.put(rs.getString(1), new ColumnSpec(rs.getString(2), rs.getBoolean(3), rs.getString(4)));
                    String special = rs.getString(5) + rs.getString(6);
                    if (!special.isBlank()) {
                        generatedOrIdentity.put(rs.getString(1), special);
                    }
                }
            }
        }
        if (table.equals(SchemaContract.CHUNK_TABLE) && actual.containsKey(SchemaContract.EMBEDDING_COLUMN)) {
            facts.put("embedding_column_type", actual.get(SchemaContract.EMBEDDING_COLUMN).type());
        }
        for (Map.Entry<String, ColumnSpec> e : expected.entrySet()) {
            String column = table + "." + e.getKey();
            ColumnSpec want = e.getValue();
            ColumnSpec got = actual.get(e.getKey());
            if (got == null) {
                issue(Code.COLUMN_MISSING, "column " + column, want.type(), "absent");
                continue;
            }
            if (!want.type().equals(got.type())) {
                if (e.getKey().equals(SchemaContract.EMBEDDING_COLUMN)) {
                    issue(Code.EMBEDDING_DIMENSION_INCOMPATIBLE, "column " + column,
                            want.type() + " (stored vectors are never converted, truncated, padded or re-embedded "
                                    + "automatically; an owner decision is required)", got.type());
                } else {
                    issue(Code.COLUMN_TYPE_MISMATCH, "column " + column, want.type(), got.type());
                }
            }
            if (want.notNull() != got.notNull()) {
                issue(Code.COLUMN_NULLABILITY_MISMATCH, "column " + column,
                        want.notNull() ? "NOT NULL" : "nullable", got.notNull() ? "NOT NULL" : "nullable");
            }
            if (!Objects.equals(want.defaultExpr(), got.defaultExpr())) {
                issue(Code.COLUMN_DEFAULT_MISMATCH, "column " + column,
                        String.valueOf(want.defaultExpr()), String.valueOf(got.defaultExpr()));
            }
            if (generatedOrIdentity.containsKey(e.getKey())) {
                issue(Code.COLUMN_DEFAULT_MISMATCH, "column " + column, "plain column",
                        "identity/generated " + generatedOrIdentity.get(e.getKey()));
            }
        }
        for (String name : actual.keySet()) {
            if (!expected.containsKey(name)) {
                issue(Code.UNEXPECTED_COLUMN, "column " + table + "." + name, "absent", actual.get(name).type());
            }
        }
    }

    // ------------------------------------------------------------------ constraints and indexes

    private void checkConstraints(String table) throws SQLException {
        Map<String, String> actual = new LinkedHashMap<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT conname, pg_get_constraintdef(oid) FROM pg_constraint "
                        + "WHERE conrelid = to_regclass(?) AND contype IN ('p', 'u', 'f', 'c', 'x', 't') ORDER BY conname")) {
            ps.setString(1, "public." + table);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    actual.put(rs.getString(1), rs.getString(2));
                }
            }
        }
        Set<String> expectedNames = new HashSet<>();
        for (ObjectSpec spec : expectedConstraints(table)) {
            expectedNames.add(spec.name());
            String got = actual.get(spec.name());
            if (got == null) {
                issue(Code.CONSTRAINT_MISSING, "constraint " + table + "." + spec.name(), spec.definition(), "absent");
            } else if (!spec.definition().equals(got)) {
                issue(Code.CONSTRAINT_MISMATCH, "constraint " + table + "." + spec.name(), spec.definition(), got);
            }
        }
        for (Map.Entry<String, String> e : actual.entrySet()) {
            if (!expectedNames.contains(e.getKey())) {
                issue(Code.UNEXPECTED_CONSTRAINT, "constraint " + table + "." + e.getKey(), "absent", e.getValue());
            }
        }
    }

    private record IndexState(String definition, boolean valid, boolean ready) {
    }

    private void checkIndexes(String table) throws SQLException {
        Map<String, IndexState> actual = new LinkedHashMap<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT c.relname, pg_get_indexdef(i.indexrelid), i.indisvalid, i.indisready "
                        + "FROM pg_index i JOIN pg_class c ON c.oid = i.indexrelid "
                        + "WHERE i.indrelid = to_regclass(?) ORDER BY c.relname")) {
            ps.setString(1, "public." + table);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    actual.put(rs.getString(1), new IndexState(rs.getString(2), rs.getBoolean(3), rs.getBoolean(4)));
                }
            }
        }
        Set<String> known = new HashSet<>();
        for (ObjectSpec spec : expectedConstraintIndexes(table)) {
            known.add(spec.name());
            requireIndex(table, spec, actual.get(spec.name()), true);
        }
        for (ObjectSpec spec : expectedSecondaryIndexes(table)) {
            known.add(spec.name());
            // In the adoption modes the V1.1 indexes may be absent (V1.1 creates them), but a present
            // index must be exactly equivalent, valid and ready.
            requireIndex(table, spec, actual.get(spec.name()), mode == ConformanceMode.FULL);
        }
        if (table.equals(SchemaContract.CHUNK_TABLE)) {
            known.add(ANN_INDEX.name());
            IndexState ann = actual.get(ANN_INDEX.name());
            if (mode == ConformanceMode.FULL) {
                requireIndex(table, ANN_INDEX, ann, true);
                facts.put("ann_index", ann == null ? "absent" : "valid=" + ann.valid() + ",ready=" + ann.ready());
            } else if (ann != null) {
                issue(Code.ANN_INDEX_PRESENT_WITHOUT_HISTORY, "index " + ANN_INDEX.name(),
                        "absent before adoption at V1 (created by V2)",
                        ann.definition() + " valid=" + ann.valid() + " ready=" + ann.ready());
            }
        }
        for (Map.Entry<String, IndexState> e : actual.entrySet()) {
            if (!known.contains(e.getKey())) {
                issue(Code.UNEXPECTED_INDEX, "index " + e.getKey(), "absent", e.getValue().definition()
                        + " valid=" + e.getValue().valid() + " ready=" + e.getValue().ready());
            }
        }
    }

    private void requireIndex(String table, ObjectSpec spec, IndexState state, boolean required) {
        String object = "index " + table + "." + spec.name();
        if (state == null) {
            if (required) {
                issue(Code.INDEX_MISSING, object, spec.definition(), "absent");
            }
            return;
        }
        if (!spec.definition().equals(state.definition())) {
            issue(Code.INDEX_MISMATCH, object, spec.definition(), state.definition());
        }
        if (!state.valid() || !state.ready()) {
            issue(Code.INDEX_INVALID, object, "indisvalid=true, indisready=true",
                    "indisvalid=" + state.valid() + ", indisready=" + state.ready());
        }
    }

    // ------------------------------------------------------------------ expected structure per mode

    /**
     * The application tables: V1's two tables, plus, for a fully migrated database, the V3 job table and
     * the V4/V5 platform tables.
     */
    private List<String> applicationTables() {
        if (mode != ConformanceMode.FULL) {
            return List.of(SchemaContract.DOCUMENT_TABLE, SchemaContract.CHUNK_TABLE);
        }
        List<String> tables = new ArrayList<>(List.of(
                SchemaContract.DOCUMENT_TABLE, SchemaContract.CHUNK_TABLE, SchemaContract.JOB_TABLE));
        tables.addAll(PlatformSchema.TABLES);
        return tables;
    }

    private static boolean isV1Table(String table) {
        return table.equals(SchemaContract.DOCUMENT_TABLE) || table.equals(SchemaContract.CHUNK_TABLE);
    }

    private static <T> List<T> concat(List<T> first, List<T> second) {
        List<T> all = new ArrayList<>(first);
        all.addAll(second);
        return all;
    }

    private Map<String, ColumnSpec> expectedColumns(String table) {
        if (table.equals(SchemaContract.JOB_TABLE)) {
            return JOB_COLUMNS;
        }
        if (PlatformSchema.COLUMNS.containsKey(table)) {
            return PlatformSchema.COLUMNS.get(table);
        }
        if (mode == ConformanceMode.FULL) {
            Map<String, ColumnSpec> columns = new LinkedHashMap<>(COLUMNS.get(table));
            columns.putAll(table.equals(SchemaContract.DOCUMENT_TABLE) ? V3_DOCUMENT_COLUMNS : Map.of());
            columns.putAll(table.equals(SchemaContract.DOCUMENT_TABLE) ? V5_DOCUMENT_COLUMNS : V4_V5_CHUNK_COLUMNS);
            return columns;
        }
        return COLUMNS.get(table);
    }

    private List<ObjectSpec> expectedConstraints(String table) {
        if (table.equals(SchemaContract.JOB_TABLE)) {
            return JOB_CONSTRAINTS;
        }
        if (PlatformSchema.CONSTRAINTS.containsKey(table)) {
            return PlatformSchema.CONSTRAINTS.get(table);
        }
        if (mode != ConformanceMode.FULL) {
            return CONSTRAINTS.get(table);
        }
        return table.equals(SchemaContract.DOCUMENT_TABLE)
                ? concat(V3_DOCUMENT_CONSTRAINTS, V5_DOCUMENT_EXTRA_CONSTRAINTS)
                : concat(CONSTRAINTS.get(table), V4_V5_CHUNK_EXTRA_CONSTRAINTS);
    }

    private List<ObjectSpec> expectedConstraintIndexes(String table) {
        if (table.equals(SchemaContract.JOB_TABLE)) {
            return JOB_CONSTRAINT_INDEXES;
        }
        if (PlatformSchema.CONSTRAINT_INDEXES.containsKey(table)) {
            return PlatformSchema.CONSTRAINT_INDEXES.get(table);
        }
        if (mode != ConformanceMode.FULL) {
            return CONSTRAINT_INDEXES.get(table);
        }
        return table.equals(SchemaContract.DOCUMENT_TABLE)
                ? concat(V3_DOCUMENT_CONSTRAINT_INDEXES, V5_DOCUMENT_EXTRA_CONSTRAINT_INDEXES)
                : CONSTRAINT_INDEXES.get(table);
    }

    private List<ObjectSpec> expectedSecondaryIndexes(String table) {
        if (table.equals(SchemaContract.JOB_TABLE)) {
            return JOB_SECONDARY_INDEXES;
        }
        if (PlatformSchema.SECONDARY_INDEXES.containsKey(table)) {
            return PlatformSchema.SECONDARY_INDEXES.get(table);
        }
        if (mode != ConformanceMode.FULL) {
            return SECONDARY_INDEXES.get(table);
        }
        return table.equals(SchemaContract.DOCUMENT_TABLE)
                ? concat(V3_DOCUMENT_SECONDARY_INDEXES, V5_DOCUMENT_EXTRA_SECONDARY_INDEXES)
                : concat(SECONDARY_INDEXES.get(table), V5_CHUNK_EXTRA_SECONDARY_INDEXES);
    }

    // ------------------------------------------------------------------ functions

    /** The V4 purge function: present, SECURITY DEFINER, owned by the schema owner, no PUBLIC EXECUTE. */
    private void checkPurgeFunction() throws SQLException {
        String object = "function " + PURGE_FUNCTION;
        if (!exists("SELECT to_regprocedure('public." + PURGE_FUNCTION + "') IS NOT NULL")) {
            issue(Code.FUNCTION_MISSING, object, "present (V4)", "absent");
            return;
        }
        String oid = "to_regprocedure('public." + PURGE_FUNCTION + "')";
        if (!exists("SELECT prosecdef FROM pg_proc WHERE oid = " + oid)) {
            issue(Code.FUNCTION_MISMATCH, object, "SECURITY DEFINER", "SECURITY INVOKER");
        }
        String config = singleOrNull("SELECT array_to_string(proconfig, ',') FROM pg_proc WHERE oid = " + oid);
        if (!"search_path=pg_catalog, public".equals(config)) {
            issue(Code.FUNCTION_MISMATCH, object, "SET search_path = pg_catalog, public", String.valueOf(config));
        }
        String owner = single("SELECT pg_get_userbyid(proowner) FROM pg_proc WHERE oid = " + oid);
        if (!SchemaContract.ROLE_SCHEMA_OWNER.equals(owner)) {
            issue(Code.OWNERSHIP_MISMATCH, object, SchemaContract.ROLE_SCHEMA_OWNER, owner);
        }
        if (exists("SELECT proacl IS NULL OR EXISTS (SELECT 1 FROM aclexplode(proacl) a WHERE a.grantee = 0) "
                + "FROM pg_proc WHERE oid = " + oid)) {
            issue(Code.PUBLIC_PRIVILEGE_PRESENT, object, "no PUBLIC EXECUTE", "PUBLIC EXECUTE granted");
        }
    }

    // ------------------------------------------------------------------ history

    private void checkHistory() throws SQLException {
        boolean viaView = exists("SELECT to_regclass('public." + SchemaContract.STATUS_VIEW + "') IS NOT NULL")
                && exists("SELECT has_table_privilege('public." + SchemaContract.STATUS_VIEW + "', 'SELECT')");
        String source = viaView ? SchemaContract.STATUS_VIEW : SchemaContract.HISTORY_TABLE;
        if (!viaView && !exists("SELECT has_table_privilege('public." + SchemaContract.HISTORY_TABLE + "', 'SELECT')")) {
            issue(Code.HISTORY_MISSING, SchemaContract.HISTORY_TABLE, "readable migration status", "no read access");
            return;
        }
        Map<String, Integer> expected = SchemaContract.migrationManifest();
        Map<String, String[]> rows = new LinkedHashMap<>();
        boolean failed = false;
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT version, type, checksum, success FROM public." + source
                        + " WHERE version IS NOT NULL ORDER BY installed_rank")) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String version = rs.getString(1);
                    boolean success = rs.getBoolean(4);
                    if (!success) {
                        failed = true;
                        issue(Code.HISTORY_FAILED_MIGRATION, "migration " + version, "success",
                                "failed (see docs/database/RECOVERY_RUNBOOK.md)");
                    }
                    rows.put(version, new String[]{rs.getString(2), rs.getString(3)});
                }
            }
        }
        facts.put("history_versions", String.join(",", rows.keySet()));
        for (Map.Entry<String, Integer> e : expected.entrySet()) {
            String[] row = rows.get(e.getKey());
            if (row == null) {
                issue(Code.HISTORY_VERSION_MISSING, "migration " + e.getKey(), "applied", "absent");
            } else if ("BASELINE".equals(row[0])) {
                if (!SchemaContract.ADOPTION_BASELINE_VERSION.equals(e.getKey())) {
                    issue(Code.HISTORY_UNEXPECTED_VERSION, "migration " + e.getKey(),
                            "baseline only at version " + SchemaContract.ADOPTION_BASELINE_VERSION, "baseline");
                }
            } else if (!String.valueOf(e.getValue()).equals(row[1])) {
                issue(Code.HISTORY_CHECKSUM_MISMATCH, "migration " + e.getKey(), String.valueOf(e.getValue()), row[1]);
            }
        }
        for (String version : rows.keySet()) {
            if (!expected.containsKey(version)) {
                issue(Code.HISTORY_UNEXPECTED_VERSION, "migration " + version, "not part of this build", "applied");
            }
        }
        facts.put("history_failed", String.valueOf(failed));
    }

    // ------------------------------------------------------------------ roles and privileges

    private void checkRolesAndPrivileges(boolean tablesPresent) throws SQLException {
        boolean enforce = mode != ConformanceMode.ADOPTION_V1_STRUCTURE;
        List<ConformanceIssue> found = new ArrayList<>();

        Set<String> presentRoles = new HashSet<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT rolname, rolsuper, rolcreatedb, rolcreaterole, rolreplication, rolbypassrls, rolcanlogin "
                        + "FROM pg_roles WHERE rolname = ANY (?)")) {
            ps.setArray(1, connection.createArrayOf("text", SchemaContract.ROLES.toArray()));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String role = rs.getString(1);
                    presentRoles.add(role);
                    if (rs.getBoolean(2) || rs.getBoolean(3) || rs.getBoolean(4) || rs.getBoolean(5) || rs.getBoolean(6)) {
                        found.add(new ConformanceIssue(Code.ROLE_ATTRIBUTE_MISMATCH, "role " + role,
                                "NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS", "elevated attribute"));
                    }
                    if (role.equals(SchemaContract.ROLE_SCHEMA_OWNER) && rs.getBoolean(7)) {
                        found.add(new ConformanceIssue(Code.ROLE_ATTRIBUTE_MISMATCH, "role " + role, "NOLOGIN", "LOGIN"));
                    }
                }
            }
        }
        for (String role : SchemaContract.ROLES) {
            if (!presentRoles.contains(role)) {
                found.add(new ConformanceIssue(Code.ROLE_MISSING, "role " + role, "present (bootstrap)", "absent"));
            }
        }
        facts.put("roles_present", String.join(",", new java.util.TreeSet<>(presentRoles)));

        if (presentRoles.containsAll(SchemaContract.ROLES)) {
            List<String> memberships = new ArrayList<>();
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT g.rolname, u.rolname, am.inherit_option, am.set_option, am.admin_option "
                            + "FROM pg_auth_members am JOIN pg_roles g ON g.oid = am.roleid JOIN pg_roles u ON u.oid = am.member "
                            + "WHERE u.rolname = ANY (?) OR g.rolname = ANY (?) ORDER BY 1, 2")) {
                ps.setArray(1, connection.createArrayOf("text", SchemaContract.ROLES.toArray()));
                ps.setArray(2, connection.createArrayOf("text", SchemaContract.ROLES.toArray()));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        memberships.add(rs.getString(1) + "<-" + rs.getString(2) + " inherit=" + rs.getBoolean(3)
                                + " set=" + rs.getBoolean(4) + " admin=" + rs.getBoolean(5));
                    }
                }
            }
            String expectedMembership = SchemaContract.ROLE_SCHEMA_OWNER + "<-" + SchemaContract.ROLE_MIGRATOR
                    + " inherit=false set=true admin=false";
            if (!memberships.equals(List.of(expectedMembership))) {
                found.add(new ConformanceIssue(Code.ROLE_MEMBERSHIP_MISMATCH, "role memberships",
                        "[" + expectedMembership + "]", memberships.toString()));
            }

            String marker = singleOrNull("SELECT shobj_description(oid, 'pg_database') FROM pg_database WHERE datname = current_database()");
            if (!SchemaContract.DATABASE_MARKER.equals(marker)) {
                found.add(new ConformanceIssue(Code.DATABASE_MARKER_MISSING, "database comment",
                        SchemaContract.DATABASE_MARKER, String.valueOf(marker)));
            }
            String dbOwner = single("SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname = current_database()");
            if (!SchemaContract.ROLE_SCHEMA_OWNER.equals(dbOwner)) {
                found.add(new ConformanceIssue(Code.OWNERSHIP_MISMATCH, "database", SchemaContract.ROLE_SCHEMA_OWNER, dbOwner));
            }
            String schemaOwner = single("SELECT pg_get_userbyid(nspowner) FROM pg_namespace WHERE nspname = 'public'");
            if (!SchemaContract.ROLE_SCHEMA_OWNER.equals(schemaOwner)) {
                found.add(new ConformanceIssue(Code.OWNERSHIP_MISMATCH, "schema public", SchemaContract.ROLE_SCHEMA_OWNER, schemaOwner));
            }
            if (exists("SELECT datacl IS NULL OR EXISTS (SELECT 1 FROM aclexplode(datacl) a WHERE a.grantee = 0) "
                    + "FROM pg_database WHERE datname = current_database()")) {
                found.add(new ConformanceIssue(Code.PUBLIC_PRIVILEGE_PRESENT, "database",
                        "no PUBLIC privileges (CONNECT/TEMPORARY revoked)", "PUBLIC privileges present"));
            }
            if (exists("SELECT nspacl IS NULL OR EXISTS (SELECT 1 FROM aclexplode(nspacl) a WHERE a.grantee = 0) "
                    + "FROM pg_namespace WHERE nspname = 'public'")) {
                found.add(new ConformanceIssue(Code.PUBLIC_PRIVILEGE_PRESENT, "schema public",
                        "no PUBLIC privileges", "PUBLIC privileges present"));
            }
            for (String runtime : List.of(SchemaContract.ROLE_INGEST, SchemaContract.ROLE_READER)) {
                if (!exists("SELECT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '" + runtime + "')")) {
                    continue; // reported as ROLE_MISSING
                }
                if (exists("SELECT has_database_privilege('" + runtime + "', current_database(), 'CREATE') "
                        + "OR has_database_privilege('" + runtime + "', current_database(), 'TEMPORARY') "
                        + "OR has_schema_privilege('" + runtime + "', 'public', 'CREATE')")) {
                    found.add(new ConformanceIssue(Code.EXCESS_PRIVILEGE, "role " + runtime,
                            "no CREATE/TEMPORARY on the database, no CREATE on schema public", "granted"));
                }
            }
            if (tablesPresent) {
                for (String table : applicationTables()) {
                    if (!relationExists(table)) {
                        continue; // reported as TABLE_MISSING
                    }
                    String owner = single("SELECT pg_get_userbyid(relowner) FROM pg_class WHERE oid = to_regclass('public." + table + "')");
                    if (!SchemaContract.ROLE_SCHEMA_OWNER.equals(owner)) {
                        found.add(new ConformanceIssue(Code.OWNERSHIP_MISMATCH, "table " + table, SchemaContract.ROLE_SCHEMA_OWNER, owner));
                    }
                }
                if (mode == ConformanceMode.FULL) {
                    checkRuntimeTablePrivileges(found);
                }
            }
        }
        if (enforce) {
            issues.addAll(found);
        } else {
            facts.put("bootstrap_state", found.isEmpty() ? "applied" : "not applied (" + found.size() + " finding(s))");
        }
    }

    private void checkRuntimeTablePrivileges(List<ConformanceIssue> found) throws SQLException {
        Map<String, Set<String>> expected = Map.of(
                SchemaContract.ROLE_INGEST, Set.of("SELECT", "INSERT", "UPDATE", "DELETE"),
                SchemaContract.ROLE_READER, Set.of("SELECT"));
        List<String> all = List.of("SELECT", "INSERT", "UPDATE", "DELETE", "TRUNCATE", "REFERENCES", "TRIGGER");
        // Absent roles and relations are reported elsewhere (ROLE_MISSING, TABLE_MISSING, HISTORY_MISSING);
        // their privileges are not probed, so the report stays classified instead of failing on an error.
        for (String role : expected.keySet()) {
            if (!exists("SELECT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '" + role + "')")) {
                continue;
            }
            for (String table : applicationTables()) {
                if (!relationExists(table)) {
                    continue;
                }
                Set<String> wanted = table.equals(SchemaContract.JOB_TABLE) ? JOB_PRIVILEGES.get(role)
                        : PlatformSchema.PRIVILEGES.containsKey(table)
                        ? PlatformSchema.PRIVILEGES.get(table).getOrDefault(role, Set.of())
                        : expected.get(role);
                for (String privilege : all) {
                    boolean has = exists("SELECT has_table_privilege('" + role + "', 'public." + table + "', '" + privilege + "')");
                    boolean want = wanted.contains(privilege);
                    if (has != want) {
                        found.add(new ConformanceIssue(want ? Code.PRIVILEGE_MISSING : Code.EXCESS_PRIVILEGE,
                                "role " + role + " on " + table, (want ? "" : "no ") + privilege, has ? "granted" : "not granted"));
                    }
                }
            }
            for (String privilege : relationExists(SchemaContract.HISTORY_TABLE) ? all : List.<String>of()) {
                if (exists("SELECT has_table_privilege('" + role + "', 'public." + SchemaContract.HISTORY_TABLE + "', '" + privilege + "')")) {
                    found.add(new ConformanceIssue(Code.EXCESS_PRIVILEGE, "role " + role + " on " + SchemaContract.HISTORY_TABLE,
                            "no access (services read only " + SchemaContract.STATUS_VIEW + ")", privilege));
                }
            }
            if (exists("SELECT to_regprocedure('public." + PURGE_FUNCTION + "') IS NOT NULL")) {
                boolean has = exists("SELECT has_function_privilege('" + role + "', 'public." + PURGE_FUNCTION + "', 'EXECUTE')");
                boolean want = role.equals(SchemaContract.ROLE_READER);
                if (has != want) {
                    found.add(new ConformanceIssue(want ? Code.PRIVILEGE_MISSING : Code.EXCESS_PRIVILEGE,
                            "role " + role + " on " + PURGE_FUNCTION, (want ? "" : "no ") + "EXECUTE",
                            has ? "granted" : "not granted"));
                }
            }
            if (relationExists(SchemaContract.STATUS_VIEW)
                    && !exists("SELECT has_table_privilege('" + role + "', 'public." + SchemaContract.STATUS_VIEW + "', 'SELECT')")) {
                found.add(new ConformanceIssue(Code.PRIVILEGE_MISSING, "role " + role + " on " + SchemaContract.STATUS_VIEW, "SELECT", "not granted"));
            }
        }
    }

    /**
     * Runtime privileges on the V3 job table: the ingestion role records jobs but cannot delete them (audit
     * trail); the retrieval role has no access.
     */
    static final Map<String, Set<String>> JOB_PRIVILEGES = Map.of(
            SchemaContract.ROLE_INGEST, Set.of("SELECT", "INSERT", "UPDATE"),
            SchemaContract.ROLE_READER, Set.of());

    // ------------------------------------------------------------------ helpers

    private boolean relationExists(String name) throws SQLException {
        return exists("SELECT to_regclass('public." + name + "') IS NOT NULL");
    }

    private void issue(Code code, String object, String expected, String actual) {
        issues.add(new ConformanceIssue(code, object, expected, actual));
    }

    private String single(String sql) throws SQLException {
        String value = singleOrNull(sql);
        if (value == null) {
            throw new SQLException("catalog query returned no value: " + sql);
        }
        return value;
    }

    private String singleOrNull(String sql) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    private boolean exists(String sql) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            return rs.next() && rs.getBoolean(1);
        }
    }

    /** Compares a dotted numeric version such as {@code 0.8.1} with a minimum. Non-numeric parts fail. */
    public static boolean atLeast(String version, int[] minimum) {
        String[] parts = version.split("\\.");
        for (int i = 0; i < minimum.length; i++) {
            int v;
            try {
                v = i < parts.length ? Integer.parseInt(parts[i]) : 0;
            } catch (NumberFormatException e) {
                return false;
            }
            if (v != minimum[i]) {
                return v > minimum[i];
            }
        }
        return true;
    }

    private static <V> Map<String, V> ordered(Object... keyValues) {
        Map<String, V> map = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            @SuppressWarnings("unchecked")
            V value = (V) keyValues[i + 1];
            map.put((String) keyValues[i], value);
        }
        return java.util.Collections.unmodifiableMap(map);
    }
}
