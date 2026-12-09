package com.learning.rag.it;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.learning.rag.DocumentIngestionServiceApplication;
import com.learning.rag.config.DatabaseSchemaReadiness;
import com.learning.rag.service.EmbeddingService;
import com.learning.rag.service.StreamingIngestionService;
import com.learning.rag.support.HermeticSpringBootTest;
import com.rag.learning.db.contract.EmbeddingValidationException;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.conformance.RuntimeSchemaVerifier.SchemaNotReadyException;
import com.rag.learning.db.it.DisposablePostgres;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.db.it.SyntheticCorpus;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * M1.1-B application integration (HD-04) for the ingestion service, against a disposable PostgreSQL 17
 * database migrated by the database-migrations command line (profile db-it; never a developer
 * database). The provider client stays a Mockito mock (hermetic configuration), so no model provider
 * is called.
 *
 * <ul>
 *   <li>Startup verifies the migrated schema with the least-privilege runtime role and changes no
 *       schema object (no DDL, no migration).</li>
 *   <li>Ingestion persists documents, chunks and exact 3072-dimension vectors through the real schema.</li>
 *   <li>An embedding of the wrong dimension is rejected with a classified error before persistence and
 *       the whole document is rolled back (M1.1-C, DEF-004): no truncation, padding or partial rows.</li>
 *   <li>Startup fails, without changing anything, on an unmigrated database, with the wrong role, or on
 *       an unmanaged legacy-shaped database.</li>
 * </ul>
 */
@HermeticSpringBootTest
class IngestionDatabaseIT {

    private static final long SEED = 7_000_001L;
    private static String database;
    private static List<String> catalogBeforeStartup;

    @DynamicPropertySource
    static void disposableDatabase(DynamicPropertyRegistry registry) throws Exception {
        DisposablePostgres.require(Server.PG17);
        database = DisposablePostgres.freshMigratedDatabase("ingest_app");
        catalogBeforeStartup = DisposablePostgres.catalogSnapshot(Server.PG17, database);
        registry.add("spring.datasource.url", () -> DisposablePostgres.url(Server.PG17, database));
        registry.add("spring.datasource.username", () -> SchemaContract.ROLE_INGEST);
        registry.add("spring.datasource.password", () -> DisposablePostgres.rolePassword(SchemaContract.ROLE_INGEST));
        registry.add("rag.database.schema-validation.enabled", () -> "true");
    }

    @AfterAll
    static void dropDatabases() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    @Autowired
    private DatabaseSchemaReadiness readiness;

    @Autowired
    private StreamingIngestionService ingestion;

    @Autowired
    private EmbeddingService embeddingService;

    @Autowired
    private Environment env;

    @Test
    void startupVerifiedTheMigratedSchemaWithTheRuntimeRoleAndChangedNoSchemaObject() throws Exception {
        assertThat(readiness.result()).isNotNull();
        assertThat(readiness.result().runtimeRole()).isEqualTo(SchemaContract.ROLE_INGEST);
        assertThat(readiness.annIndexAvailable()).isTrue();
        assertThat(env.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("none");
        assertThat(env.getProperty("spring.flyway.enabled")).isEqualTo("false");
        assertThat(env.getProperty("spring.sql.init.mode")).isEqualTo("never");
        assertThat(DisposablePostgres.catalogSnapshot(Server.PG17, database)).isEqualTo(catalogBeforeStartup);
    }

    @Test
    void ingestsADocumentWithExactVectorsThroughTheMigratedSchema() throws Exception {
        when(embeddingService.generateEmbedding(anyString()))
                .thenAnswer(inv -> SyntheticCorpus.vector(SEED, inv.getArgument(0, String.class).hashCode(), 3072));
        Path dir = Files.createTempDirectory(Path.of(System.getProperty("user.dir")), "ingest-it");
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            text.append("Paragraph ").append(i).append(": synthetic ingestion text about vector search, ")
                    .append("halfvec indexes and exact reranking. Ünïcødé ✓.\n\n");
        }
        Path file = Files.writeString(dir.resolve("synthetic-ingest.md"), text, StandardCharsets.UTF_8);

        ingestion.ingestDocumentStreaming(file.toFile(), "synthetic-ingest.md", "md");

        Map<String, String> stored = new HashMap<>();
        int totalChunks;
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement()) {
            try (ResultSet rs = s.executeQuery("SELECT total_chunks FROM document_master WHERE filename = 'synthetic-ingest.md'")) {
                assertThat(rs.next()).isTrue();
                totalChunks = rs.getInt(1);
            }
            try (ResultSet rs = s.executeQuery("SELECT ch.content, ch.embedding::text FROM document_chunks ch "
                    + "JOIN document_master dm ON dm.id = ch.document_id WHERE dm.filename = 'synthetic-ingest.md' "
                    + "ORDER BY ch.chunk_index")) {
                while (rs.next()) {
                    stored.put(rs.getString(1), rs.getString(2));
                }
            }
        }
        assertThat(totalChunks).isGreaterThan(1);
        assertThat(stored).hasSize(totalChunks);
        stored.forEach((content, vectorText) -> {
            float[] expected = SyntheticCorpus.vector(SEED, content.hashCode(), 3072);
            String[] parts = vectorText.substring(1, vectorText.length() - 1).split(",");
            assertThat(parts).hasSize(3072);
            for (int i = 0; i < parts.length; i++) {
                assertThat(Float.floatToIntBits(Float.parseFloat(parts[i])))
                        .as("component %d", i).isEqualTo(Float.floatToIntBits(expected[i]));
            }
        });
        assertThat(DisposablePostgres.catalogSnapshot(Server.PG17, database)).isEqualTo(catalogBeforeStartup);
    }

    @Test
    void aWrongDimensionEmbeddingIsRejectedBeforePersistenceAndTheDocumentIsRolledBack() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        // The first chunk gets a valid vector, later chunks a 768-dimension one: nothing may remain.
        when(embeddingService.generateEmbedding(anyString())).thenAnswer(inv -> calls.getAndIncrement() == 0
                ? SyntheticCorpus.vector(SEED, 1, 3072) : SyntheticCorpus.vector(SEED, 2, 768));
        Path dir = Files.createTempDirectory(Path.of(System.getProperty("user.dir")), "ingest-it");
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            text.append("Paragraph ").append(i).append(": synthetic text for a rejected embedding.\n\n");
        }
        Path file = Files.writeString(dir.resolve("synthetic-rejected.md"), text, StandardCharsets.UTF_8);

        assertThatThrownBy(() -> ingestion.ingestDocumentStreaming(file.toFile(), "synthetic-rejected.md", "md"))
                .hasRootCauseInstanceOf(EmbeddingValidationException.class)
                .rootCause().satisfies(root -> assertThat(((EmbeddingValidationException) root).code())
                        .isEqualTo(EmbeddingValidationException.Code.EMBEDDING_DIMENSION_MISMATCH));
        assertThat(calls.get()).isGreaterThanOrEqualTo(2);

        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT (SELECT count(*) FROM document_master WHERE filename = 'synthetic-rejected.md'), "
                     + "(SELECT count(*) FROM document_chunks ch JOIN document_master dm ON dm.id = ch.document_id "
                     + "WHERE dm.filename = 'synthetic-rejected.md'), "
                     + "(SELECT count(*) FROM document_chunks WHERE content LIKE '%for a rejected embedding%')")) {
            rs.next();
            assertThat(rs.getInt(1)).as("document rows").isZero();
            assertThat(rs.getInt(2)).as("chunk rows").isZero();
            assertThat(rs.getInt(3)).as("orphan chunk rows").isZero();
        }
        assertThat(DisposablePostgres.catalogSnapshot(Server.PG17, database)).isEqualTo(catalogBeforeStartup);
    }

    // ------------------------------------------------------------------ startup refusals

    private static Throwable startupFailure(String db, String user, String password) {
        List<String> args = new ArrayList<>(List.of(
                "--spring.profiles.active=test",
                "--spring.datasource.url=" + DisposablePostgres.url(Server.PG17, db),
                "--spring.datasource.username=" + user,
                "--spring.datasource.password=" + password,
                "--rag.database.schema-validation.enabled=true",
                "--spring.main.web-application-type=none"));
        try (var ignored = new SpringApplicationBuilder(DocumentIngestionServiceApplication.class)
                .run(args.toArray(String[]::new))) {
            return null;
        } catch (Throwable t) {
            return t;
        }
    }

    private static SchemaNotReadyException schemaNotReady(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause()) {
            if (t instanceof SchemaNotReadyException e) {
                return e;
            }
        }
        throw new AssertionError("startup did not fail with SchemaNotReadyException", failure);
    }

    @Test
    void startupFailsOnABootstrappedButUnmigratedDatabaseAndCreatesNothing() throws Exception {
        String db = DisposablePostgres.createDatabase(Server.PG17, "ingest_unmigrated");
        DisposablePostgres.bootstrap(db);
        List<String> before = DisposablePostgres.catalogSnapshot(Server.PG17, db);
        Throwable failure = startupFailure(db, SchemaContract.ROLE_INGEST,
                DisposablePostgres.rolePassword(SchemaContract.ROLE_INGEST));
        assertThat(failure).isNotNull();
        assertThat(schemaNotReady(failure).report().issueCodes()).contains("TABLE_MISSING", "HISTORY_MISSING");
        assertThat(DisposablePostgres.catalogSnapshot(Server.PG17, db)).isEqualTo(before);
    }

    @Test
    void startupFailsWithTheReaderRoleOrTheMigratorRole() {
        Throwable reader = startupFailure(database, SchemaContract.ROLE_READER,
                DisposablePostgres.rolePassword(SchemaContract.ROLE_READER));
        assertThat(schemaNotReady(reader).report().issueCodes()).contains("PRIVILEGE_MISSING");
        Throwable migrator = startupFailure(database, SchemaContract.ROLE_MIGRATOR,
                DisposablePostgres.rolePassword(SchemaContract.ROLE_MIGRATOR));
        assertThat(schemaNotReady(migrator).report().issueCodes()).contains("RUNTIME_ROLE_NOT_LEAST_PRIVILEGE");
    }

    @Test
    void startupFailsOnAnUnmanagedLegacyShapedDatabase() throws Exception {
        String db = DisposablePostgres.createDatabase(Server.PG17, "ingest_legacy");
        String v0b = DisposablePostgres.resource("legacy-fixtures/V0b_init_43d1e36.sql").replaceAll("(?m)--.*$", "");
        try (Connection c = DisposablePostgres.admin(Server.PG17, db); Statement s = c.createStatement()) {
            for (String statement : v0b.split(";")) {
                if (!statement.isBlank() && !statement.contains("hnsw")) {
                    s.execute(statement);
                }
            }
        }
        List<String> before = DisposablePostgres.catalogSnapshot(Server.PG17, db);
        Throwable failure = startupFailure(db, DisposablePostgres.adminUser(Server.PG17),
                System.getenv("RAG_IT_ADMIN_PASSWORD"));
        assertThat(schemaNotReady(failure).report().issueCodes())
                .contains("DATABASE_MARKER_MISSING", "HISTORY_MISSING", "RUNTIME_ROLE_NOT_LEAST_PRIVILEGE");
        assertThatThrownBy(() -> { throw failure; }).hasStackTraceContaining("never migrate");
        assertThat(DisposablePostgres.catalogSnapshot(Server.PG17, db)).isEqualTo(before);
    }
}
