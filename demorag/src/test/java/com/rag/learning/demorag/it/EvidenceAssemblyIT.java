package com.rag.learning.demorag.it;

import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.db.it.SyntheticCorpus;
import com.rag.learning.demorag.api.RagStatus;
import com.rag.learning.demorag.service.ChunkResult;
import com.rag.learning.demorag.service.ChunkRetrievalService;
import com.rag.learning.demorag.service.EmbeddingService;
import com.rag.learning.demorag.service.EnhancedRagService;
import com.rag.learning.demorag.service.RagAnswer;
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
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import reactor.core.publisher.Flux;

import javax.sql.DataSource;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Evidence assembly against a disposable, migrated PostgreSQL 17 database read by rag_reader (Batch 2B):
 *
 * <ul>
 *   <li>AC-M1.3-03 (DEF-015) harness scenario: with a context budget too small for every neighbour, all
 *       top-K matched chunks are in the prompt, in rank order, before any adjacent chunk.</li>
 *   <li>AC-M1.3-05 (PERF-002): adjacency is one statement, whatever the number of matches (statements are
 *       counted on the connection).</li>
 *   <li>DEF-008: a PENDING (staged) document is never retrieved or used as a neighbour, even when it is
 *       the nearest one; once published (READY) it is.</li>
 * </ul>
 * Generated vectors only; the chat model and the embedding client are Mockito mocks.
 */
@HermeticSpringBootTest
class EvidenceAssemblyIT {

    private static final long SEED = 31_415_926L;
    private static final int DIM = SchemaContract.EMBEDDING_DIMENSIONS;
    private static final float[] QUERY = unit(SyntheticCorpus.vector(SEED, 0, DIM));
    private static String database;

    /** Matches: id -> target cosine similarity to QUERY (rank order alpha-2, beta-4, alpha-6, gamma-0, beta-8; gamma-5 is 6th). */
    private static final Map<String, Double> SIMILAR = Map.of(
            "alpha-2", 0.95, "beta-4", 0.90, "alpha-6", 0.85, "gamma-0", 0.80, "beta-8", 0.75, "gamma-5", 0.70);

    /** Statements prepared or created on any connection while recording. */
    static final List<String> STATEMENTS = Collections.synchronizedList(new ArrayList<>());
    static volatile boolean recording;

    @DynamicPropertySource
    static void disposableDatabase(DynamicPropertyRegistry registry) throws Exception {
        DisposablePostgres.require(Server.PG17);
        database = DisposablePostgres.freshMigratedDatabase("evidence");
        try (Connection c = DisposablePostgres.connect(database, SchemaContract.ROLE_INGEST)) {
            int n = 1;
            for (String doc : List.of("alpha", "beta", "gamma", "filler1", "filler2", "filler3", "filler4")) {
                insertDocument(c, doc, "READY");
                for (int i = 0; i < 10; i++) {
                    String id = doc + "-" + i;
                    float[] v = SIMILAR.containsKey(id) ? similar(SIMILAR.get(id), n) : unit(SyntheticCorpus.vector(SEED, n, DIM));
                    insertChunk(c, doc, i, "Chunk " + id + ". " + "Synthetic evidence text for the assembly harness. ".repeat(4), v);
                    n++;
                }
            }
            insertDocument(c, "staged", SchemaContract.DOCUMENT_STATUS_PENDING);
            for (int i = 0; i < 3; i++) {
                insertChunk(c, "staged", i, "Chunk staged-" + i + " of an unpublished document.", i == 1 ? QUERY : similar(0.99, 900 + i));
            }
        }
        registry.add("spring.datasource.url", () -> DisposablePostgres.url(Server.PG17, database));
        registry.add("spring.datasource.username", () -> SchemaContract.ROLE_READER);
        registry.add("spring.datasource.password", () -> DisposablePostgres.rolePassword(SchemaContract.ROLE_READER));
        registry.add("rag.database.schema-validation.enabled", () -> "true");
        registry.add("rag.retrieval.top-k", () -> "5");
        // ADR-0009: the test doubles stand in for the configured models; doubles cost nothing (not real prices).
        // The real durable budget runs and writes its reservations as rag_reader.
        registry.add("rag.pricing.models", () -> "gemini-2.5-flash:0:0,gemini-embedding-001:0:0");
        registry.add("rag.retrieval.adjacent-chunk-count", () -> "1");
        // Room for the five matches (~70 tokens each) and only part of the nine neighbours.
        registry.add("rag.prompt.max-context-tokens", () -> "520");
    }

    @AfterAll
    static void dropDatabases() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    /** Counts statements on every connection of the application's data source. */
    @TestConfiguration(proxyBeanMethods = false)
    static class StatementCounting {
        @Bean
        static BeanPostProcessor countingDataSource() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (!(bean instanceof DataSource dataSource) || bean instanceof DelegatingDataSource) {
                        return bean;
                    }
                    return new DelegatingDataSource(dataSource) {
                        @Override
                        public Connection getConnection() throws SQLException {
                            return counting(super.getConnection());
                        }
                    };
                }
            };
        }

        static Connection counting(Connection target) {
            return (Connection) Proxy.newProxyInstance(EvidenceAssemblyIT.class.getClassLoader(), new Class<?>[] {Connection.class},
                    (proxy, method, args) -> {
                        if (recording && (method.getName().equals("prepareStatement") || method.getName().equals("createStatement")
                                || method.getName().equals("prepareCall"))) {
                            STATEMENTS.add(args != null && args.length > 0 && args[0] instanceof String sql ? sql : "<statement>");
                        }
                        try {
                            return method.invoke(target, args);
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
        }
    }

    @Autowired
    private ChunkRetrievalService retrieval;

    @Autowired
    private EnhancedRagService enhancedRagService;

    @Autowired
    private RagService ragService;

    @Autowired
    private EmbeddingService embeddingService;

    @Autowired
    private GoogleGenAiChatModel chatModel;

    @BeforeEach
    void resetMocks() throws Exception {
        reset(embeddingService, chatModel);
        when(embeddingService.generateEmbedding(anyString())).thenReturn(QUERY);
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage("synthetic answer"))))));
    }

    @Test
    void allTopKMatchesArePlacedInRankOrderBeforeAnyAdjacentChunk() throws Exception {
        RagAnswer answer = enhancedRagService.answer("harness question");

        assertThat(answer.status()).isEqualTo(RagStatus.ANSWERED);
        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).stream(prompt.capture());
        String system = prompt.getValue().getInstructions().get(0).getText();
        Matcher headers = Pattern.compile("\\[(\\d+)] Source: (\\w+)\\.md \\(chunk (\\d+), (match \\d+|adjacent)\\)").matcher(system);
        List<String> order = new ArrayList<>();
        while (headers.find()) {
            order.add(headers.group(2) + "-" + headers.group(3) + ":" + headers.group(4));
        }
        assertThat(order).startsWith("alpha-2:match 1", "beta-4:match 2", "alpha-6:match 3", "gamma-0:match 4", "beta-8:match 5");
        List<String> rest = order.subList(5, order.size());
        assertThat(rest).isNotEmpty().allMatch(s -> s.endsWith(":adjacent"));
        assertThat(rest.size()).as("the budget left neighbours out").isLessThan(9);
        assertThat(rest).first().isEqualTo("alpha-1:adjacent");
        assertThat(system).doesNotContain("gamma-5").doesNotContain("staged-");
        assertThat(answer.evidence()).hasSize(order.size());
        // The provider calls were reserved in the durable ledger before they were made (ADR-0009).
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); java.sql.Statement s = c.createStatement();
             java.sql.ResultSet rs = s.executeQuery("SELECT string_agg(DISTINCT call_kind || ':' || entry, ',' "
                     + "ORDER BY call_kind || ':' || entry) FROM rag_usage_ledger WHERE subject = 'anonymous'")) {
            assertThat(rs.next()).isTrue();
            assertThat(rs.getString(1)).isEqualTo("EMBEDDING:RESERVED,GENERATION:RESERVED");
        }
    }

    @Test
    void adjacencyIsOneStatementWhateverTheNumberOfMatches() {
        int withoutAdjacency = statements(() -> retrieval.retrieveEvidence(QUERY, 5, 0.3, 0));
        int oneMatch = statements(() -> retrieval.retrieveEvidence(QUERY, 1, 0.3, 1));
        int fiveMatches = statements(() -> retrieval.retrieveEvidence(QUERY, 5, 0.3, 1));
        int widerWindow = statements(() -> retrieval.retrieveEvidence(QUERY, 5, 0.3, 3));

        assertThat(oneMatch).isEqualTo(fiveMatches).isEqualTo(widerWindow).isEqualTo(withoutAdjacency + 1);
        recording = true;
        STATEMENTS.clear();
        ChunkRetrievalService.Evidence evidence = retrieval.retrieveEvidence(QUERY, 5, 0.3, 1);
        recording = false;
        assertThat(STATEMENTS.stream().filter(s -> s.contains("unnest(")).count()).isEqualTo(1);
        assertThat(evidence.matched()).extracting(ChunkResult::getId).containsExactly("alpha-2", "beta-4", "alpha-6", "gamma-0", "beta-8");
        assertThat(evidence.adjacent()).extracting(ChunkResult::getId).containsExactlyInAnyOrder(
                "alpha-1", "alpha-3", "alpha-5", "alpha-7", "beta-3", "beta-5", "beta-7", "beta-9", "gamma-1");
    }

    @Test
    void aStagedDocumentIsNeverRetrievedUntilItIsPublished() throws Exception {
        ChunkRetrievalService.RetrievalOutcome outcome = retrieval.retrieve(QUERY);
        assertThat(outcome.rankedCandidates()).extracting(ChunkResult::getDocumentId).doesNotContain("staged");
        assertThat(outcome.path()).isEqualTo(ChunkRetrievalService.SearchPath.EXACT);
        assertThat(outcome.fallbackReason()).isEqualTo(ChunkRetrievalService.FALLBACK_ANN_CANDIDATES_NOT_READY);
        assertThat(outcome.rankedCandidates().get(0).getId()).isEqualTo("alpha-2");
        assertThat(retrieval.findChunkByIndex("staged", 1)).isEmpty();

        try (Connection c = DisposablePostgres.connect(database, SchemaContract.ROLE_INGEST); Statement s = c.createStatement()) {
            s.executeUpdate("UPDATE document_master SET status = 'READY' WHERE id = 'staged'");
        }
        try {
            ChunkRetrievalService.RetrievalOutcome published = retrieval.retrieve(QUERY);
            assertThat(published.path()).isEqualTo(ChunkRetrievalService.SearchPath.ANN_EXACT_RERANK);
            assertThat(published.fallbackReason()).isNull();
            assertThat(published.rankedCandidates().get(0).getId()).isEqualTo("staged-1");
        } finally {
            try (Connection c = DisposablePostgres.connect(database, SchemaContract.ROLE_INGEST); Statement s = c.createStatement()) {
                s.executeUpdate("UPDATE document_master SET status = 'PENDING' WHERE id = 'staged'");
            }
        }
    }

    @Test
    void noMatchAboveTheThresholdIsAnAbstentionWithoutAModelCall() throws Exception {
        float[] unrelated = unit(SyntheticCorpus.vector(SEED + 7, 1, DIM));
        when(embeddingService.generateEmbedding(anyString())).thenReturn(unrelated);
        RagAnswer answer = ragService.answer("unrelated question");
        assertThat(answer.status()).isEqualTo(RagStatus.NO_EVIDENCE);
        assertThat(answer.evidence()).isEmpty();
        verifyNoInteractions(chatModel);
    }

    private static int statements(Runnable call) {
        STATEMENTS.clear();
        recording = true;
        try {
            call.run();
        } finally {
            recording = false;
        }
        return STATEMENTS.size();
    }

    // ------------------------------------------------------------------ fixture

    private static void insertDocument(Connection c, String id, String status) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO document_master (id, filename, file_type, total_chunks, status) VALUES (?, ?, 'md', 10, ?)")) {
            ps.setString(1, id);
            ps.setString(2, id + ".md");
            ps.setString(3, status);
            ps.executeUpdate();
        }
    }

    private static void insertChunk(Connection c, String doc, int index, String content, float[] v) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO document_chunks (id, document_id, chunk_index, content, embedding, embedding_profile_key) VALUES (?, ?, ?, ?, ?, "
                        + "(SELECT content_key FROM rag_config_version WHERE kind = 'EMBEDDING' AND name = 'legacy-unversioned'))")) {
            ps.setString(1, doc + "-" + index);
            ps.setString(2, doc);
            ps.setInt(3, index);
            ps.setString(4, content);
            ps.setObject(5, SyntheticCorpus.pg("vector", v));
            ps.executeUpdate();
        }
    }

    static float[] unit(float[] v) {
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

    /** A unit vector with (about) the given cosine similarity to QUERY. */
    static float[] similar(double cosine, int noiseIndex) {
        float[] noise = unit(SyntheticCorpus.vector(SEED + 1, noiseIndex, DIM));
        double dot = 0;
        for (int i = 0; i < DIM; i++) {
            dot += (double) noise[i] * QUERY[i];
        }
        float[] orthogonal = new float[DIM];
        for (int i = 0; i < DIM; i++) {
            orthogonal[i] = (float) (noise[i] - dot * QUERY[i]);
        }
        orthogonal = unit(orthogonal);
        double sine = Math.sqrt(1 - cosine * cosine);
        float[] v = new float[DIM];
        for (int i = 0; i < DIM; i++) {
            v[i] = (float) (cosine * QUERY[i] + sine * orthogonal[i]);
        }
        return unit(v);
    }
}
