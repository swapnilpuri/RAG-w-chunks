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
import com.learning.rag.ingestion.IngestionFailedException;
import com.learning.rag.ingestion.IngestionFailureClass;
import com.learning.rag.ingestion.IngestionInstanceLock;
import com.learning.rag.ingestion.IngestionOwnershipException;
import com.learning.rag.ingestion.IngestionRecovery;
import com.learning.rag.ingestion.IngestionResult;
import com.learning.rag.ingestion.IngestionStore;
import com.learning.rag.service.EmbeddingService;
import com.learning.rag.service.StreamingIngestionService;
import com.learning.rag.support.HermeticTestProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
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
 *   <li>Batch 2B (HD-05, DEF-008, DEF-012): identical content is skipped with zero provider calls whatever
 *       the filename; changed content under a reused filename is a new document; no provider call runs
 *       inside a database transaction and a PENDING document is never visible as READY; a failed run
 *       leaves no rows, is classified and retryable, and its retry is idempotent; concurrent identical
 *       ingestions produce exactly one document; startup recovery removes interrupted staging.</li>
 *   <li>REV-B2B-03: the running service owns the single-instance ingestion lock; a second application
 *       instance against the same database fails to start and leaves the active ingestion untouched.</li>
 * </ul>
 *
 * <p>Provider vectors are unit-norm since Batch 2B (embedding norm validation at write, AC-M1.3-07); the
 * mocks normalize the synthetic vectors, which are otherwise stored bit-identically as before.
 */
@SpringBootTest
@ActiveProfiles("test")
@HermeticTestProperties // isolation, but the real ingestion ownership (not @HermeticSpringBootTest's refusing double)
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
        registry.add("rag.ingestion.recover-on-startup", () -> "true");
        registry.add("rag.ingestion.instance-lock.heartbeat-interval", () -> "1s");
        registry.add("embedding.batch-size", () -> "4");
    }

    /** The synthetic vector of {@code key}, scaled to unit L2 norm (float arithmetic, as a provider returns it). */
    static float[] unitVector(int key, int dimensions) {
        float[] v = SyntheticCorpus.vector(SEED, key, dimensions);
        double sum = 0;
        for (float x : v) {
            sum += (double) x * x;
        }
        float norm = (float) Math.sqrt(sum);
        for (int i = 0; i < v.length; i++) {
            v[i] /= norm;
        }
        return v;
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
    private com.rag.learning.core.registry.ContentAddressedId ingestionEmbeddingProfile;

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
                .thenAnswer(inv -> unitVector(inv.getArgument(0, String.class).hashCode(), 3072));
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
        // Provenance (ADR-0005, FR-EMB-004, FR-CHK-014): every chunk names the registered embedding profile and
        // carries its exact [start, end) span in the canonical text, in document order.
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT count(*), "
                     + "count(*) FILTER (WHERE ch.embedding_profile_key = " + ingestionEmbeddingProfile.contentKey() + "), "
                     + "count(*) FILTER (WHERE ch.source_end - ch.source_start = length(ch.content)), "
                     + "bool_and(ch.source_start > coalesce(prev_start, -1)), "
                     + "(SELECT count(*) FROM rag_config_version WHERE id = '" + ingestionEmbeddingProfile.id() + "' "
                     + "AND body = '" + ingestionEmbeddingProfile.canonicalBody() + "' "
                     + "AND content_key = " + ingestionEmbeddingProfile.contentKey() + ") "
                     + "FROM (SELECT x.*, lag(x.source_start) OVER (ORDER BY x.chunk_index) AS prev_start "
                     + "FROM document_chunks x JOIN document_master dm ON dm.id = x.document_id "
                     + "WHERE dm.filename = 'synthetic-ingest.md') ch")) {
            assertThat(rs.next()).isTrue();
            assertThat(rs.getInt(1)).isEqualTo(totalChunks);
            assertThat(rs.getInt(2)).as("chunks with the profile").isEqualTo(totalChunks);
            assertThat(rs.getInt(3)).as("chunks whose span length equals their text").isEqualTo(totalChunks);
            assertThat(rs.getBoolean(4)).as("spans in document order").isTrue();
            assertThat(rs.getInt(5)).as("profile registered").isEqualTo(1);
        }
        assertThat(ingestionEmbeddingProfile.id()).startsWith("embedding:");
        stored.forEach((content, vectorText) -> {
            float[] expected = unitVector(content.hashCode(), 3072);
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
                ? unitVector(1, 3072) : unitVector(2, 768));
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

    // ------------------------------------------------------------------ Batch 2B: identity, staging, failures

    private static Path file(String name, String content) throws Exception {
        Path dir = Files.createTempDirectory(Path.of(System.getProperty("user.dir")), "ingest-it");
        return Files.writeString(dir.resolve(name), content, StandardCharsets.UTF_8);
    }

    private static String paragraphs(String tag, int count) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < count; i++) {
            text.append("Paragraph ").append(i).append(" of ").append(tag)
                    .append(": synthetic ingestion text about identity, staging and retries.\n\n");
        }
        return text.toString();
    }

    private static List<List<Object>> rows(String sql, Object... params) throws Exception {
        try (Connection c = DisposablePostgres.admin(Server.PG17, database);
             java.sql.PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            List<List<Object>> out = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                int n = rs.getMetaData().getColumnCount();
                while (rs.next()) {
                    List<Object> row = new ArrayList<>();
                    for (int i = 1; i <= n; i++) {
                        row.add(rs.getObject(i));
                    }
                    out.add(row);
                }
            }
            return out;
        }
    }

    private void unitEmbeddings(AtomicInteger calls) throws Exception {
        when(embeddingService.generateEmbedding(anyString())).thenAnswer(inv -> {
            calls.incrementAndGet();
            return unitVector(inv.getArgument(0, String.class).hashCode(), 3072);
        });
    }

    @Autowired
    private IngestionStore store;

    @Autowired
    private IngestionRecovery recovery;

    @Test
    void identicalContentIsSkippedWithZeroProviderCallsWhateverTheFilename() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        unitEmbeddings(calls);
        String content = paragraphs("identity", 30);
        IngestionResult first = ingestion.ingestDocumentStreaming(file("identity-a.md", content).toFile(), "identity-a.md", "md");
        int callsAfterFirst = calls.get();
        assertThat(first.status()).isEqualTo(IngestionResult.Status.SUCCEEDED);

        IngestionResult renamed = ingestion.ingestDocumentStreaming(
                file("identity-b.txt", "\uFEFF" + content.replace("\n", "\r\n")).toFile(), "identity-b.txt", "txt");

        assertThat(renamed.status()).isEqualTo(IngestionResult.Status.SKIPPED_DUPLICATE);
        assertThat(renamed.documentId()).isEqualTo(first.documentId());
        assertThat(calls.get()).as("provider calls for the duplicate").isEqualTo(callsAfterFirst);
        assertThat(rows("SELECT count(*), min(status), min(content_hash) FROM document_master WHERE content_hash = ?",
                first.contentHash())).containsExactly(List.of(1L, "READY", first.contentHash()));
        assertThat(rows("SELECT status, document_id, content_hash FROM ingestion_job WHERE id = ?", renamed.jobId()))
                .containsExactly(List.of("SKIPPED_DUPLICATE", first.documentId(), first.contentHash()));
    }

    @Test
    void changedContentUnderAReusedFilenameIsASeparateDocument() throws Exception {
        unitEmbeddings(new AtomicInteger());
        IngestionResult v1 = ingestion.ingestDocumentStreaming(file("reused.md", paragraphs("version one", 8)).toFile(), "reused.md", "md");
        IngestionResult v2 = ingestion.ingestDocumentStreaming(file("reused.md", paragraphs("version two", 8)).toFile(), "reused.md", "md");

        assertThat(v2.status()).isEqualTo(IngestionResult.Status.SUCCEEDED);
        assertThat(v2.documentId()).isNotEqualTo(v1.documentId());
        assertThat(rows("SELECT count(*), count(DISTINCT content_hash) FROM document_master WHERE filename = 'reused.md' "
                + "AND status = 'READY'")).containsExactly(List.of(2L, 2L));
    }

    @Test
    void noProviderCallRunsInsideATransactionAndAStagedDocumentIsNeverReady() throws Exception {
        List<String> violations = new java.util.concurrent.CopyOnWriteArrayList<>();
        AtomicInteger calls = new AtomicInteger();
        when(embeddingService.generateEmbedding(anyString())).thenAnswer(inv -> {
            calls.incrementAndGet();
            if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
                violations.add("transaction active on the ingestion thread");
            }
            List<List<Object>> state = rows("SELECT status FROM document_master WHERE filename = 'staged.md'");
            if (!state.equals(List.of(List.of("PENDING")))) {
                violations.add("document state during embedding: " + state);
            }
            List<List<Object>> open = rows("SELECT count(*) FROM pg_stat_activity WHERE usename = ? "
                    + "AND state LIKE 'idle in transaction%'", SchemaContract.ROLE_INGEST);
            if (!open.equals(List.of(List.of(0L)))) {
                violations.add("open runtime-role transactions during embedding: " + open);
            }
            return unitVector(inv.getArgument(0, String.class).hashCode(), 3072);
        });

        IngestionResult result = ingestion.ingestDocumentStreaming(file("staged.md", paragraphs("staged", 40)).toFile(), "staged.md", "md");

        assertThat(calls.get()).isEqualTo(result.chunkCount()).isGreaterThan(4);
        assertThat(violations).isEmpty();
        assertThat(rows("SELECT status, total_chunks FROM document_master WHERE id = ?", result.documentId()))
                .containsExactly(List.of("READY", result.chunkCount()));
    }

    @Test
    void aFailedRunLeavesNoRowsIsClassifiedRetryableAndItsRetryIsIdempotent() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        when(embeddingService.generateEmbedding(anyString())).thenAnswer(inv -> {
            if (calls.incrementAndGet() == 6) { // after the first batch of 4 chunks was written
                throw new java.io.IOException("synthetic provider outage");
            }
            return unitVector(inv.getArgument(0, String.class).hashCode(), 3072);
        });
        Path retried = file("retried.md", paragraphs("retried", 120)); // about 11 chunks

        assertThatThrownBy(() -> ingestion.ingestDocumentStreaming(retried.toFile(), "retried.md", "md"))
                .isInstanceOfSatisfying(IngestionFailedException.class, e -> {
                    assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.EMBEDDING_FAILURE);
                    assertThat(e.retryable()).isTrue();
                });
        assertThat(rows("SELECT count(*) FROM document_master WHERE filename = 'retried.md'")).containsExactly(List.of(0L));
        assertThat(rows("SELECT count(*) FROM document_chunks WHERE content LIKE '%of retried:%'")).containsExactly(List.of(0L));
        assertThat(rows("SELECT status, failure_class, retryable, attempt, finished_at IS NOT NULL, "
                + "failure_message NOT LIKE '%outage%' FROM ingestion_job WHERE filename = 'retried.md'"))
                .containsExactly(List.of("FAILED", "EMBEDDING_FAILURE", true, 1, true, true));
        assertThat(calls.get()).as("the failure came after a written batch").isEqualTo(6);

        unitEmbeddings(new AtomicInteger());
        IngestionResult retry = ingestion.ingestDocumentStreaming(retried.toFile(), "retried.md", "md");
        IngestionResult again = ingestion.ingestDocumentStreaming(retried.toFile(), "retried.md", "md");

        assertThat(retry.status()).isEqualTo(IngestionResult.Status.SUCCEEDED);
        assertThat(again.status()).isEqualTo(IngestionResult.Status.SKIPPED_DUPLICATE);
        assertThat(rows("SELECT attempt FROM ingestion_job WHERE id = ?", retry.jobId())).containsExactly(List.of(2));
        assertThat(rows("SELECT count(*), sum(total_chunks) FROM document_master WHERE filename = 'retried.md'"))
                .containsExactly(List.of(1L, (long) retry.chunkCount()));
        assertThat(rows("SELECT count(*) FROM document_chunks WHERE document_id = ?", retry.documentId()))
                .containsExactly(List.of((long) retry.chunkCount()));
    }

    @Test
    void concurrentIdenticalIngestionsProduceExactlyOneDocument() throws Exception {
        when(embeddingService.generateEmbedding(anyString())).thenAnswer(inv -> {
            Thread.sleep(5);
            return unitVector(inv.getArgument(0, String.class).hashCode(), 3072);
        });
        String content = paragraphs("concurrent", 12);
        int writers = 6;
        java.util.concurrent.CyclicBarrier start = new java.util.concurrent.CyclicBarrier(writers);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(writers);
        List<java.util.concurrent.Future<Object>> outcomes = new ArrayList<>();
        for (int i = 0; i < writers; i++) {
            Path f = file("concurrent-" + i + ".md", content);
            outcomes.add(pool.submit(() -> {
                start.await();
                try {
                    return ingestion.ingestDocumentStreaming(f.toFile(), f.getFileName().toString(), "md").status().name();
                } catch (IngestionFailedException e) {
                    return e.failureClass().name();
                }
            }));
        }
        List<Object> results = new ArrayList<>();
        for (var o : outcomes) {
            results.add(o.get(120, java.util.concurrent.TimeUnit.SECONDS));
        }
        pool.shutdown();

        assertThat(results).filteredOn("SUCCEEDED"::equals).hasSize(1);
        assertThat(results).allMatch(r -> List.of("SUCCEEDED", "SKIPPED_DUPLICATE", "DUPLICATE_IN_PROGRESS").contains(r));
        assertThat(rows("SELECT count(*), min(status) FROM document_master WHERE filename LIKE 'concurrent-%'"))
                .containsExactly(List.of(1L, "READY"));
        assertThat(rows("SELECT count(*) FROM document_master WHERE status = 'PENDING'")).containsExactly(List.of(0L));
    }

    @Test
    void aFileWithoutExtractableTextIsAFailedJobAndNoDocument() throws Exception {
        assertThatThrownBy(() -> ingestion.ingestDocumentStreaming(file("blank.txt", "\uFEFF \r\n\t ").toFile(), "blank.txt", "txt"))
                .isInstanceOfSatisfying(IngestionFailedException.class, e ->
                        assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.NO_EXTRACTABLE_TEXT));
        assertThat(rows("SELECT count(*) FROM document_master WHERE filename = 'blank.txt'")).containsExactly(List.of(0L));
        assertThat(rows("SELECT status, failure_class, retryable, content_hash FROM ingestion_job WHERE filename = 'blank.txt'"))
                .containsExactly(java.util.Arrays.asList("FAILED", "NO_EXTRACTABLE_TEXT", false, null));
    }

    @Test
    void recoveryRemovesInterruptedStagingAndMarksRunningJobsInterrupted() throws Exception {
        assertThat(recovery.recovered()).as("startup recovery ran on a clean database").containsExactly(0, 0);
        String hash = "ab".repeat(32);
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement()) {
            s.execute("INSERT INTO document_master (id, filename, file_type, total_chunks, metadata, ingested_at, content_hash, status) "
                    + "VALUES ('interrupted-doc', 'interrupted.md', 'md', 0, '{}', LOCALTIMESTAMP, '" + hash + "', 'PENDING')");
            s.execute("INSERT INTO document_chunks (id, document_id, chunk_index, content, embedding, embedding_profile_key, token_count, created_at) "
                    + "SELECT 'interrupted-chunk', 'interrupted-doc', 0, 'staged text', embedding, embedding_profile_key, 1, LOCALTIMESTAMP "
                    + "FROM document_chunks LIMIT 1");
            s.execute("INSERT INTO ingestion_job (id, correlation_id, filename, file_type, content_hash, status) "
                    + "VALUES ('interrupted-job', 'c', 'interrupted.md', 'md', '" + hash + "', 'RUNNING')");
        }

        int[] recovered = store.recoverInterrupted();

        assertThat(recovered).containsExactly(1, 1);
        assertThat(rows("SELECT count(*) FROM document_master WHERE id = 'interrupted-doc'")).containsExactly(List.of(0L));
        assertThat(rows("SELECT count(*) FROM document_chunks WHERE id = 'interrupted-chunk'")).containsExactly(List.of(0L));
        assertThat(rows("SELECT status, failure_class, retryable FROM ingestion_job WHERE id = 'interrupted-job'"))
                .containsExactly(List.of("FAILED", "INTERRUPTED", true));
        assertThat(store.recoverInterrupted()).as("repeatable").containsExactly(0, 0);
    }

    // ------------------------------------------------------------------ REV-B2B-03: single instance

    @Autowired
    private IngestionInstanceLock instanceLock;

    @Test
    void theRunningServiceOwnsTheSingleInstanceLockAndASecondInstanceFailsClosed() throws Exception {
        assertThat(instanceLock.owned()).isTrue();
        assertThat(rows("SELECT count(*) FROM pg_locks WHERE locktype = 'advisory' AND granted AND pid = ?",
                instanceLock.backendPid())).containsExactly(List.of(1L));
        // An active ingestion of this instance: a PENDING document and a RUNNING job.
        String hash = "cd".repeat(32);
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement()) {
            s.execute("INSERT INTO document_master (id, filename, file_type, total_chunks, metadata, ingested_at, content_hash, status) "
                    + "VALUES ('active-doc', 'active.md', 'md', 0, '{}', LOCALTIMESTAMP, '" + hash + "', 'PENDING')");
            s.execute("INSERT INTO ingestion_job (id, correlation_id, filename, file_type, content_hash, status) "
                    + "VALUES ('active-job', 'c', 'active.md', 'md', '" + hash + "', 'RUNNING')");
        }
        try {
            // With and without startup recovery: disabling recovery never disables ownership (REV-B2B-03-R1).
            for (String recover : new String[] {"true", "false"}) {
                List<String> args = List.of("--spring.profiles.active=test",
                        "--spring.datasource.url=" + DisposablePostgres.url(Server.PG17, database),
                        "--spring.datasource.username=" + SchemaContract.ROLE_INGEST,
                        "--spring.datasource.password=" + DisposablePostgres.rolePassword(SchemaContract.ROLE_INGEST),
                        "--rag.database.schema-validation.enabled=true",
                        "--rag.ingestion.recover-on-startup=" + recover,
                        "--spring.main.web-application-type=none");
                Throwable failure = null;
                try (var ignored = new SpringApplicationBuilder(DocumentIngestionServiceApplication.class)
                        .run(args.toArray(String[]::new))) {
                    // must not start
                } catch (Throwable t) {
                    failure = t;
                }
                assertThat(failure).as("the second instance must not start (recover-on-startup=%s)", recover).isNotNull();
                assertThat(failure).hasRootCauseInstanceOf(IngestionOwnershipException.class)
                        .rootCause().hasMessageContaining("another ingestion instance owns this database");
                assertThat(rows("SELECT status FROM document_master WHERE id = 'active-doc'")).containsExactly(List.of("PENDING"));
                assertThat(rows("SELECT status FROM ingestion_job WHERE id = 'active-job'")).containsExactly(List.of("RUNNING"));
                assertThat(instanceLock.owned()).as("the first instance still owns ingestion").isTrue();
            }
        } finally {
            try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement()) {
                s.execute("DELETE FROM document_master WHERE id = 'active-doc'");
                s.execute("DELETE FROM ingestion_job WHERE id = 'active-job'");
            }
        }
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
