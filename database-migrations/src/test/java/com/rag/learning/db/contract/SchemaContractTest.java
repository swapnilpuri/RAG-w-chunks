package com.rag.learning.db.contract;

import com.rag.learning.db.it.DisposablePostgres;
import org.flywaydb.core.api.Location;
import org.flywaydb.core.internal.resolver.ChecksumCalculator;
import org.flywaydb.core.internal.resource.classpath.ClassPathResource;
import org.junit.jupiter.api.Test;

import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * M1.1-B / M1.1-C: the Java schema contract agrees with the versioned migrations, and the recorded
 * migration manifest matches Flyway's own checksums, so the services can verify the history without
 * Flyway. Pure unit test (no database).
 */
class SchemaContractTest {

    private static final List<String> SCRIPTS = List.of(
            "V1__baseline_document_schema.sql",
            "V1_1__secondary_indexes.sql",
            "V1_2__runtime_grants_and_status_view.sql",
            "V2__halfvec_hnsw_cosine_index.sql",
            "V3__ingestion_identity_and_jobs.sql",
            "V4__registry_provenance_traces_usage.sql",
            "V5__knowledge_base_scope_and_access.sql");

    @Test
    void manifestListsEveryMigrationInOrderWithFlywayChecksums() {
        Map<String, Integer> computed = new LinkedHashMap<>();
        Location location = new Location("classpath:" + SchemaContract.MIGRATION_LOCATION);
        for (String script : SCRIPTS) {
            ClassPathResource resource = new ClassPathResource(location, SchemaContract.MIGRATION_LOCATION + "/" + script,
                    getClass().getClassLoader(), StandardCharsets.UTF_8);
            String version = script.substring(1, script.indexOf("__")).replace('_', '.');
            computed.put(version, ChecksumCalculator.calculate(resource));
        }
        assertThat(SchemaContract.migrationManifest())
                .as("db/rag-migrations-manifest.properties must be updated together with the migrations: %s", computed)
                .containsExactlyEntriesOf(computed);
        assertThat(SchemaContract.latestVersion()).isEqualTo("5");
    }

    @Test
    void migrationDirectoryContainsExactlyTheManifestScripts() throws Exception {
        URL dir = getClass().getClassLoader().getResource(SchemaContract.MIGRATION_LOCATION);
        assertThat(dir).isNotNull();
        try (Stream<Path> files = Files.list(Path.of(dir.toURI()))) {
            assertThat(files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".sql")))
                    .containsExactlyInAnyOrderElementsOf(SCRIPTS);
        }
        assertThat(DisposablePostgres.resource(SchemaContract.MIGRATION_LOCATION + "/V2__halfvec_hnsw_cosine_index.sql.conf"))
                .isEqualToIgnoringNewLines("executeInTransaction=false");
    }

    @Test
    void dimensionAgreesWithTheVersionedSchemaAndTheAnnIndex() throws Exception {
        assertThat(SchemaContract.EMBEDDING_DIMENSIONS).isEqualTo(3072);
        String v1 = sql("V1__baseline_document_schema.sql");
        assertThat(v1).contains("embedding vector(3072)").doesNotContain("IF NOT EXISTS").doesNotContain("CREATE EXTENSION");
        assertThat(v1.toLowerCase()).doesNotContain("using hnsw").doesNotContain("using ivfflat");
        String v2 = sql("V2__halfvec_hnsw_cosine_index.sql");
        assertThat(v2).contains("CREATE INDEX CONCURRENTLY document_chunks_embedding_halfvec_cosine_idx")
                .contains("USING hnsw ((embedding::halfvec(3072)) halfvec_cosine_ops)")
                .contains("WITH (m = 16, ef_construction = 64)");
        assertThat(SchemaContract.ANN_INDEX_DEFINITION)
                .isEqualTo("CREATE INDEX document_chunks_embedding_halfvec_cosine_idx ON public.document_chunks USING hnsw "
                        + "(((embedding)::halfvec(3072)) halfvec_cosine_ops) WITH (m='16', ef_construction='64')");
    }

    /**
     * The one statement allowed to delete rows: the body of V4's trace-retention function, which runs only
     * when called (never during migration) and is checked separately below.
     */
    private static final String PURGE_FUNCTION_BODY = """
                WITH deleted AS (
                    DELETE FROM public.rag_trace
                     WHERE started_at < CURRENT_TIMESTAMP - GREATEST(retention, INTERVAL '1 hour')
                    RETURNING 1)
                SELECT count(*)::integer FROM deleted
            """;

    @Test
    void migrationsNeverCreateExtensionsDropDataOrUseSuperuserFeatures() throws Exception {
        for (String script : SCRIPTS) {
            String text = sql(script).replace("\r\n", "\n");
            if (script.startsWith("V4__")) {
                assertThat(text).as("the V4 purge function body, exactly once").containsOnlyOnce(PURGE_FUNCTION_BODY);
                text = text.replace(PURGE_FUNCTION_BODY, "");
            }
            String sql = text.toUpperCase();
            assertThat(sql).as(script).doesNotContain("DROP TABLE").doesNotContain("TRUNCATE")
                    .doesNotContain("DELETE FROM").doesNotContain("CREATE EXTENSION").doesNotContain("ALTER SYSTEM")
                    .doesNotContain("CREATE ROLE").doesNotContain("SUPERUSER");
        }
    }

    /**
     * V4 (NFR-PRV-003): the purge function deletes only traces (steps follow by cascade), never younger than
     * one hour, runs as its owner with a fixed search path, and only the query service may execute it.
     */
    @Test
    void theV4PurgeFunctionIsBoundedAndNotPublic() throws Exception {
        String v4 = sql("V4__registry_provenance_traces_usage.sql").replace("\r\n", "\n");
        assertThat(PURGE_FUNCTION_BODY).contains("DELETE FROM public.rag_trace\n")
                .contains("GREATEST(retention, INTERVAL '1 hour')");
        assertThat(v4).contains("CREATE FUNCTION rag_purge_traces(retention INTERVAL) RETURNS INTEGER\n"
                        + "    LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, public\nAS $$\n" + PURGE_FUNCTION_BODY + "$$;")
                .contains("REVOKE ALL ON FUNCTION rag_purge_traces(INTERVAL) FROM PUBLIC;")
                .contains("GRANT EXECUTE ON FUNCTION rag_purge_traces(INTERVAL) TO rag_reader;");
        assertThat(v4.split("\\$\\$", -1)).as("one dollar-quoted body only").hasSize(3);
    }

    /**
     * Batch 2B (HD-05): V3 is additive. It never rewrites, deletes, hashes or re-embeds existing rows (no
     * UPDATE/DELETE/INSERT, no backfill), never touches document_chunks or the stored vectors, and the only
     * object it drops is the V1 UNIQUE(filename) constraint that HD-05 supersedes.
     */
    @Test
    void v3IsAdditiveAndDropsOnlyTheFilenameUniqueness() throws Exception {
        String v3 = sql("V3__ingestion_identity_and_jobs.sql");
        String upper = v3.toUpperCase();
        assertThat(upper).doesNotContainPattern("(?m)^\\s*(UPDATE|INSERT|DELETE|TRUNCATE|COPY)\\b")
                .doesNotContain("DOCUMENT_CHUNKS").doesNotContain("EMBEDDING").doesNotContain("CONCURRENTLY");
        assertThat(upper.split("DROP ", -1)).as("exactly one DROP").hasSize(2);
        assertThat(v3).contains("ALTER TABLE document_master DROP CONSTRAINT document_master_filename_key;")
                .contains("ADD COLUMN content_hash VARCHAR(64),")
                .contains("ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'READY';")
                .contains("CHECK (status <> 'READY' OR content_hash IS NULL OR total_chunks > 0)")
                .contains("CREATE UNIQUE INDEX document_master_content_hash_key ON document_master (content_hash)")
                .contains("GRANT SELECT, INSERT, UPDATE ON TABLE ingestion_job TO rag_ingest;");
        assertThat(v3).doesNotContain("rag_reader");
        assertThat(DisposablePostgres.class.getClassLoader()
                .getResource(SchemaContract.MIGRATION_LOCATION + "/V3__ingestion_identity_and_jobs.sql.conf"))
                .as("V3 runs in one transaction (no .conf override)").isNull();
    }

    @Test
    void bootstrapCreatesNoApplicationTables() throws Exception {
        String bootstrap = withoutComments(DisposablePostgres.resource(SchemaContract.BOOTSTRAP_SCRIPT)).toUpperCase();
        assertThat(bootstrap).doesNotContain("CREATE TABLE").doesNotContain("CREATE INDEX")
                .contains("CREATE EXTENSION IF NOT EXISTS VECTOR")
                .contains("REVOKE ALL ON SCHEMA PUBLIC FROM PUBLIC")
                .contains("WITH INHERIT FALSE, SET TRUE");
        assertThat(SchemaContract.PROTECTED_DATABASE_NAMES).contains("rag_db");
    }

    /** The executable SQL of a migration script, without "--" comment lines. */
    private static String sql(String script) throws Exception {
        return withoutComments(DisposablePostgres.resource(SchemaContract.MIGRATION_LOCATION + "/" + script));
    }

    private static String withoutComments(String sql) {
        StringBuilder sb = new StringBuilder();
        for (String line : sql.split("\\R")) {
            if (!line.strip().startsWith("--")) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }
}
