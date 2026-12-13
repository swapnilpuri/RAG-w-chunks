package com.rag.learning.demorag.it;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.stream.Collectors;

import com.rag.learning.db.contract.EmbeddingVectors;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.db.it.SyntheticCorpus;
import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.config.RetrievalProperties;
import com.rag.learning.demorag.service.ChunkResult;
import com.rag.learning.demorag.service.ChunkRetrievalService;
import com.rag.learning.demorag.service.ChunkRetrievalService.RetrievalOutcome;
import com.rag.learning.demorag.service.ChunkRetrievalService.SearchPath;
import com.rag.learning.demorag.service.EmbeddingService;
import com.rag.learning.demorag.service.EnhancedRagService;
import com.rag.learning.demorag.service.RagService;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import reactor.core.publisher.Flux;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * M1.1-C retrieval correctness (DEF-002 retrieval portion, HD-01, DEF-004; AC-M1.1-04/05) against a
 * disposable, migrated PostgreSQL 17 database read by the rag_reader role. Generated vectors only; the
 * chat model and the embedding client are Mockito mocks.
 *
 * <p>The connection pool has a single connection, so the setting-isolation checks observe the very
 * connection retrieval used.
 *
 * <p>Batch 2B (HD-06, DEF-013, DEF-014, DEF-017): the RAG flows validate the query embedding's unit norm,
 * so their mocked query vectors are normalized (cosine ranking is unchanged); an invalid query embedding
 * and a database failure are classified errors with no model call. The former assertions that the model
 * was asked to phrase "I encountered an error" / "Error processing query" are superseded (recorded in
 * docs/milestones/M1.2/SUPERSEDED_TEST_ASSERTIONS.md).
 */
@HermeticSpringBootTest
class RetrievalCorrectnessIT {

    private static final long SEED = 11_235_813L;
    private static final int DOCS = 30;
    private static final int CHUNKS = 10;
    private static final int DIM = SchemaContract.EMBEDDING_DIMENSIONS;
    private static String database;

    @DynamicPropertySource
    static void disposableDatabase(DynamicPropertyRegistry registry) throws Exception {
        DisposablePostgres.require(Server.PG17);
        database = DisposablePostgres.freshMigratedDatabase("retrieval");
        try (Connection c = DisposablePostgres.connect(database, SchemaContract.ROLE_INGEST)) {
            SyntheticCorpus.insert(c, "corr", DOCS, CHUNKS, DIM, SEED);
            // Two chunks with the identical vector (tie-break) and one zero vector (undefined cosine).
            float[] twin = SyntheticCorpus.vector(SEED + 1, 0, DIM);
            try (PreparedStatement doc = c.prepareStatement(
                    "INSERT INTO document_master (id, filename, file_type, total_chunks) VALUES (?, ?, 'md', 2)");
                 PreparedStatement chunk = c.prepareStatement(
                         "INSERT INTO document_chunks (id, document_id, chunk_index, content, embedding, embedding_profile_key) VALUES (?, ?, ?, ?, ?, "
                                 + "(SELECT content_key FROM rag_config_version WHERE kind = 'EMBEDDING' AND name = 'legacy-unversioned'))")) {
                doc.setString(1, "twins");
                doc.setString(2, "twins.md");
                doc.executeUpdate();
                doc.setString(1, "zero");
                doc.setString(2, "zero.md");
                doc.executeUpdate();
                for (String id : List.of("twin-b", "twin-a")) {
                    chunk.setString(1, id);
                    chunk.setString(2, "twins");
                    chunk.setInt(3, id.equals("twin-a") ? 0 : 1);
                    chunk.setString(4, "identical vector " + id);
                    chunk.setObject(5, SyntheticCorpus.pg("vector", twin));
                    chunk.executeUpdate();
                }
                chunk.setString(1, "zero-vector");
                chunk.setString(2, "zero");
                chunk.setInt(3, 0);
                chunk.setString(4, "zero vector");
                chunk.setObject(5, SyntheticCorpus.pg("vector", new float[DIM]));
                chunk.executeUpdate();
            }
        }
        registry.add("spring.datasource.url", () -> DisposablePostgres.url(Server.PG17, database));
        registry.add("spring.datasource.username", () -> SchemaContract.ROLE_READER);
        registry.add("spring.datasource.password", () -> DisposablePostgres.rolePassword(SchemaContract.ROLE_READER));
        registry.add("rag.database.schema-validation.enabled", () -> "true");
        // ADR-0009: the test doubles stand in for the configured models; doubles cost nothing (not real prices).
        registry.add("rag.pricing.models", () -> "gemini-2.5-flash:0:0,gemini-embedding-001:0:0");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "1");
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
    }

    @AfterAll
    static void dropDatabases() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    @Autowired
    private ChunkRetrievalService retrieval;

    @Autowired
    private RetrievalProperties properties;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private RagService ragService;

    @Autowired
    private EnhancedRagService enhancedRagService;

    @Autowired
    private EmbeddingService embeddingService;

    @Autowired
    private GoogleGenAiChatModel chatModel;

    @BeforeEach
    void resetMocks() {
        reset(embeddingService, chatModel);
    }

    private static String chunkId(int n) {
        return "corr-doc-" + (n / CHUNKS) + "-chunk-" + (n % CHUNKS);
    }

    private static boolean embedded(int n) {
        return n % 7 != 6;
    }

    private static List<String> ids(List<ChunkResult> chunks) {
        return chunks.stream().map(ChunkResult::getId).collect(Collectors.toList());
    }

    // ------------------------------------------------------------------ ranking

    @Test
    void annWithExactRerankMatchesTheExactReferenceAndScoresWithFullPrecision() {
        SplittableRandom random = new SplittableRandom(SEED);
        int queries = 0;
        int hits = 0;
        int k = properties.getTopK();
        for (int n = 0; n < DOCS * CHUNKS; n += 13) {
            if (!embedded(n)) {
                continue;
            }
            float[] query = SyntheticCorpus.vector(SEED, n, DIM);
            for (int i = 0; i < DIM; i++) {
                query[i] += (float) ((random.nextDouble() - 0.5) * 0.002);
            }
            RetrievalOutcome ann = retrieval.retrieve(query);
            List<ChunkResult> exact = retrieval.exactSearch(EmbeddingVectors.toPgVectorText(query), properties.getCandidates());
            assertThat(ann.path()).isEqualTo(SearchPath.ANN_EXACT_RERANK);
            assertThat(ann.fallbackReason()).isNull();
            assertThat(ann.rankedCandidates().get(0).getId()).as("nearest of query %d", n).isEqualTo(chunkId(n));
            assertThat(ann.rankedCandidates().get(0).getSimilarity()).isGreaterThan(0.99);
            // Stage 2 scores are the exact full-precision distances, identical to the exact path's.
            Map<String, Double> exactDistance = exact.stream()
                    .collect(Collectors.toMap(ChunkResult::getId, ChunkResult::getDistance));
            for (ChunkResult c : ann.rankedCandidates()) {
                if (exactDistance.containsKey(c.getId())) {
                    assertThat(c.getDistance()).isEqualTo(exactDistance.get(c.getId()));
                }
            }
            Set<String> annTop = new HashSet<>(ids(ann.rankedCandidates().subList(0, Math.min(k, ann.rankedCandidates().size()))));
            for (String id : ids(exact.subList(0, k))) {
                hits += annTop.contains(id) ? 1 : 0;
            }
            queries++;
        }
        double recall = hits / (double) (queries * k);
        System.out.printf("RETRIEVAL-CORRECTNESS recall@%d=%.4f over %d queries (candidates=%d, ef_search=%d)%n",
                k, recall, queries, properties.getCandidates(), properties.getEfSearch());
        assertThat(queries).isGreaterThanOrEqualTo(15);
        assertThat(recall).isGreaterThanOrEqualTo(0.9);
    }

    @Test
    void orderIsDeterministicWithAByteOrderTieBreakAndZeroVectorsAreNeverReturned() {
        float[] twin = SyntheticCorpus.vector(SEED + 1, 0, DIM);
        RetrievalOutcome first = retrieval.retrieve(twin);
        RetrievalOutcome second = retrieval.retrieve(twin);
        assertThat(ids(first.rankedCandidates()).subList(0, 2)).containsExactly("twin-a", "twin-b");
        assertThat(first.rankedCandidates().get(0).getDistance()).isEqualTo(first.rankedCandidates().get(1).getDistance());
        assertThat(ids(second.rankedCandidates())).isEqualTo(ids(first.rankedCandidates()));
        List<ChunkResult> exact = retrieval.exactSearch(EmbeddingVectors.toPgVectorText(twin), 500);
        assertThat(ids(exact).subList(0, 2)).containsExactly("twin-a", "twin-b");
        assertThat(ids(exact)).doesNotContain("zero-vector");
        assertThat(exact).allSatisfy(c -> assertThat(c.getDistance()).isNotNaN());
        assertThat(ids(first.rankedCandidates())).doesNotContain("zero-vector");
        // Chunks without an embedding are never candidates either.
        assertThat(ids(exact)).doesNotContain(chunkId(6), chunkId(13));
    }

    // ------------------------------------------------------------------ settings isolation

    @Test
    void efSearchAndPlanSettingsAreTransactionLocalAndNeverLeakAcrossPooledConnections() {
        Integer pidBefore = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
        retrieval.retrieve(SyntheticCorpus.vector(SEED, 1, DIM));
        String inside = new TransactionTemplate(transactionManager).execute(status -> {
            jdbc.query("SELECT set_config('hnsw.ef_search', ?, true), set_config('plan_cache_mode', 'force_custom_plan', true)",
                    rs -> { }, String.valueOf(properties.getEfSearch()));
            return jdbc.queryForObject("SHOW hnsw.ef_search", String.class) + "/"
                    + jdbc.queryForObject("SHOW plan_cache_mode", String.class);
        });
        assertThat(inside).isEqualTo(properties.getEfSearch() + "/force_custom_plan");
        Integer pidAfter = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
        assertThat(pidAfter).as("single pooled connection").isEqualTo(pidBefore);
        assertThat(jdbc.queryForObject("SHOW hnsw.ef_search", String.class)).isEqualTo("40");
        assertThat(jdbc.queryForObject("SHOW plan_cache_mode", String.class)).isEqualTo("auto");
    }

    // ------------------------------------------------------------------ RAG flows

    /** A synthetic vector scaled to unit L2 norm, as the provider returns query embeddings. */
    private static float[] unit(float[] v) {
        double sum = 0;
        for (float x : v) {
            sum += (double) x * x;
        }
        float norm = (float) Math.sqrt(sum);
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) {
            out[i] = v[i] / norm;
        }
        return out;
    }

    private List<String> promptsFor(Runnable call) {
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage("synthetic answer"))))));
        call.run();
        ArgumentCaptor<Prompt> prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel, atLeastOnce()).stream(prompts.capture());
        return prompts.getAllValues().stream().map(Prompt::getContents).collect(Collectors.toList());
    }

    @Test
    void basicAndEnhancedRagApplyTheThresholdAfterTheRerankAndEnhancedAddsAdjacentChunks() throws Exception {
        int n = 42; // document 4, chunk 2
        float[] query = unit(SyntheticCorpus.vector(SEED, n, DIM));
        when(embeddingService.generateEmbedding(anyString())).thenReturn(query);

        String basic = promptsFor(() -> assertThat(ragService.generateResponse("q")).isEqualTo("synthetic answer")).get(0);
        // Unrelated random 3072-d vectors have cosine similarity near 0, far below the 0.3 threshold.
        assertThat(basic).contains("Synthetic chunk 2 of document 4,")
                .doesNotContain("Synthetic chunk 1 of document 4,").doesNotContain("Synthetic chunk 3 of document 4,");

        reset(chatModel);
        String enhanced = promptsFor(() -> assertThat(enhancedRagService.generateResponse("q")).isEqualTo("synthetic answer")).get(0);
        assertThat(enhanced).contains("Synthetic chunk 2 of document 4,")
                .contains("Synthetic chunk 1 of document 4,").contains("Synthetic chunk 3 of document 4,")
                .doesNotContain("Synthetic chunk 2 of document 5,");
    }

    @Test
    void anInvalidQueryEmbeddingIsAClassifiedErrorNotAnEmptyAnswerAndCallsNoModel() throws Exception {
        for (float[] invalid : List.of(new float[768], SyntheticCorpus.vector(SEED, 3, DIM))) { // wrong dimension, not unit norm
            when(embeddingService.generateEmbedding(anyString())).thenReturn(invalid);
            assertThatThrownBy(() -> ragService.generateResponse("q"))
                    .isInstanceOfSatisfying(RagPipelineException.class,
                            e -> assertThat(e.code()).isEqualTo(RagErrorCode.EMBEDDING_FAILURE));
        }
        verifyNoInteractions(chatModel);
    }

    // ------------------------------------------------------------------ fallback and failures

    @Test
    void aMissingAnnIndexFallsBackToTheExactPathWithAnExplicitReasonAndDatabaseFailuresPropagate() throws Exception {
        float[] query = SyntheticCorpus.vector(SEED, 100, DIM);
        List<String> annIds = ids(retrieval.retrieve(query).rankedCandidates());
        try (Connection admin = DisposablePostgres.admin(Server.PG17, database); Statement s = admin.createStatement()) {
            s.execute("DROP INDEX CONCURRENTLY public." + SchemaContract.ANN_INDEX);
        }
        try {
            assertThat(retrieval.annIndexUsable()).isFalse();
            RetrievalOutcome fallback = retrieval.retrieve(query);
            assertThat(fallback.path()).isEqualTo(SearchPath.EXACT);
            assertThat(fallback.fallbackReason()).isEqualTo(ChunkRetrievalService.FALLBACK_ANN_INDEX_UNAVAILABLE);
            assertThat(ids(fallback.rankedCandidates()).get(0)).isEqualTo(annIds.get(0)).isEqualTo(chunkId(100));

            RetrievalProperties strict = new RetrievalProperties();
            strict.setFallbackToExact(false);
            ChunkRetrievalService strictService = new ChunkRetrievalService(jdbc, strict, transactionManager);
            assertThatThrownBy(() -> strictService.retrieve(query))
                    .isInstanceOf(ChunkRetrievalService.RetrievalUnavailableException.class)
                    .hasMessageContaining(SchemaContract.ANN_INDEX);
        } finally {
            try (Connection admin = DisposablePostgres.admin(Server.PG17, database); Statement s = admin.createStatement()) {
                for (String statement : DisposablePostgres.resource("db/rag-manual/recreate-ann-index.sql")
                        .replaceAll("(?m)--.*$", "").split(";")) {
                    if (!statement.isBlank()) {
                        s.execute(statement);
                    }
                }
            }
        }
        assertThat(retrieval.annIndexUsable()).isTrue();

        // A database failure (here: the reader loses SELECT) is an error, never "no relevant information".
        try (Connection admin = DisposablePostgres.admin(Server.PG17, database); Statement s = admin.createStatement()) {
            s.execute("REVOKE SELECT ON document_chunks FROM " + SchemaContract.ROLE_READER);
        }
        try {
            assertThatThrownBy(() -> retrieval.retrieve(query)).isInstanceOf(org.springframework.dao.DataAccessException.class);
            when(embeddingService.generateEmbedding(anyString())).thenReturn(unit(query));
            assertThatThrownBy(() -> enhancedRagService.generateResponse("q"))
                    .isInstanceOfSatisfying(RagPipelineException.class,
                            e -> assertThat(e.code()).isEqualTo(RagErrorCode.RETRIEVAL_FAILURE));
            verifyNoInteractions(chatModel);
        } finally {
            try (Connection admin = DisposablePostgres.admin(Server.PG17, database); Statement s = admin.createStatement()) {
                s.execute("GRANT SELECT ON document_chunks TO " + SchemaContract.ROLE_READER);
            }
        }
        assertThat(retrieval.retrieve(query).path()).isEqualTo(SearchPath.ANN_EXACT_RERANK);
    }

    @Test
    void theExactModeIsTheReferencePath() {
        RetrievalProperties exactMode = new RetrievalProperties();
        exactMode.setMode(RetrievalProperties.Mode.EXACT);
        ChunkRetrievalService exactService = new ChunkRetrievalService(jdbc, exactMode, transactionManager);
        float[] query = SyntheticCorpus.vector(SEED, 54, DIM); // 54 % 7 != 6: has an embedding
        RetrievalOutcome outcome = exactService.retrieve(query);
        assertThat(outcome.path()).isEqualTo(SearchPath.EXACT);
        assertThat(outcome.fallbackReason()).isNull();
        assertThat(outcome.rankedCandidates()).hasSize(exactMode.getCandidates());
        assertThat(outcome.rankedCandidates().get(0).getId()).isEqualTo(chunkId(54));
        assertThat(outcome.rankedCandidates().get(0).getDistance()).isCloseTo(0.0, within(1e-6));
        List<Double> distances = new ArrayList<>(outcome.rankedCandidates().stream().map(ChunkResult::getDistance).toList());
        assertThat(distances).isSorted();
    }
}
