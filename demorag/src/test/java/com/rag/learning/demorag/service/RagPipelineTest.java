package com.rag.learning.demorag.service;

import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.api.RagStatus;
import com.rag.learning.demorag.config.ProviderProperties;
import com.rag.learning.demorag.config.RetrievalProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.BadSqlGrammarException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.transaction.CannotCreateTransactionException;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The shared RAG flow (Batch 2B: DEF-013, DEF-014, DEF-017, PERF-004, HD-06; AC-M1.3-01, -02, -04, -07).
 * Mocks only: no provider, no database.
 */
class RagPipelineTest {

    static final int DIM = 3072;

    ChatModel chat;
    EmbeddingService embedding;
    ChunkRetrievalService retrieval;
    RetrievalProperties retrievalProperties;
    ProviderProperties providerProperties;
    AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-10T00:00:00Z"));
    int maxContextTokens = 2000;
    int maxPromptTokens = 8192;
    int answerTokens = 1024;

    @BeforeEach
    void setUp() throws Exception {
        chat = mock(ChatModel.class);
        embedding = mock(EmbeddingService.class);
        retrieval = mock(ChunkRetrievalService.class);
        retrievalProperties = new RetrievalProperties();
        providerProperties = new ProviderProperties();
        // M1.4 (FR-MDL-013): chat and embedding are Mockito doubles; the gate itself is covered by
        // CloudProviderGateTest (setup change SA-M1.4-03).
        providerProperties.setCloudEnabled(true);
        providerProperties.setGenerationTimeout(Duration.ofMillis(800));
        providerProperties.setQueryEmbeddingTimeout(Duration.ofMillis(800));
        providerProperties.setFailureThreshold(3);
        providerProperties.setOpenDuration(Duration.ofSeconds(30));
        doReturn(unit(7)).when(embedding).generateEmbedding(anyString());
        when(chat.stream(any(Prompt.class))).thenAnswer(inv -> Flux.just(response("grounded "), response("answer")));
    }

    RagPipeline pipeline() throws Exception {
        Clock clock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now.get();
            }
        };
        PromptAssembler assembler = new PromptAssembler(new ContextBuilder(maxContextTokens), PromptRendererTest.production(),
                maxPromptTokens, answerTokens);
        return new RagPipeline(chat, embedding, retrieval, retrievalProperties, providerProperties, assembler,
                new ProviderGateway(providerProperties, clock), new com.rag.learning.demorag.access.AccessScopeResolver(
                        new com.rag.learning.demorag.access.AccessDirectory() {
                            @Override
                            public List<String> readableKnowledgeBases(String subject) {
                                return List.of("kb-default");
                            }

                            @Override
                            public java.util.Set<com.rag.learning.demorag.access.Role> assignedRoles(String subject) {
                                return java.util.Set.of();
                            }
                        }), null); // no durable budget here: PriceTableTest and UsageBudgetIT cover it (SA-M3-13)
    }

    static float[] unit(int axis) {
        float[] v = new float[DIM];
        v[axis] = 1f;
        return v;
    }

    static ChatResponse response(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    void evidence(List<ChunkResult> matched, List<ChunkResult> adjacent) {
        doReturn(new ChunkRetrievalService.Evidence(new ChunkRetrievalService.RetrievalOutcome(matched,
                ChunkRetrievalService.SearchPath.ANN_EXACT_RERANK, null), matched, adjacent))
                .when(retrieval).retrieveEvidence(any(float[].class), anyInt(), anyDouble(), anyInt(), any(RetrievalScope.class));
    }

    RagErrorCode code(Supplier<?> call) {
        try {
            call.get();
        } catch (RagPipelineException e) {
            return e.code();
        }
        throw new AssertionError("expected a classified failure");
    }

    @Test
    void anAnswerUsesTheSharedContextAndTheQueryAsAUserMessage() throws Exception {
        evidence(List.of(ContextBuilderTest.chunk("payments", 4, "Settlement runs at 18:00 UTC.", 0.1)),
                List.of(ContextBuilderTest.chunk("payments", 5, "Chargebacks follow scheme rules.", null)));

        RagAnswer answer = pipeline().run("When is settlement?", RagPipeline.Strategy.ENHANCED);

        assertThat(answer.status()).isEqualTo(RagStatus.ANSWERED);
        assertThat(answer.response()).isEqualTo("grounded answer");
        assertThat(answer.strategyId()).isEqualTo("enhanced-v1");
        assertThat(answer.evidence()).extracting(i -> i.kind().name()).containsExactly("MATCH", "ADJACENT");
        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chat).stream(prompt.capture());
        assertThat(prompt.getValue().getInstructions()).hasSize(2);
        assertThat(prompt.getValue().getInstructions().get(0).getText())
                .contains("[1] Source: payments.md (chunk 4, match 1)").doesNotContain("When is settlement?");
        assertThat(prompt.getValue().getInstructions().get(1).getText()).isEqualTo("When is settlement?");
        verify(retrieval).retrieveEvidence(any(float[].class), anyInt(), anyDouble(), org.mockito.ArgumentMatchers.eq(1), any(RetrievalScope.class));
    }

    /** FR-CHAT-005: each generated delta reaches the stream in order; the answer is their concatenation. */
    @Test
    void streamingPassesEachGeneratedDeltaInOrderAndNothingForAnAbstention() throws Exception {
        evidence(List.of(ContextBuilderTest.chunk("payments", 4, "Settlement runs at 18:00 UTC.", 0.1)), List.of());
        List<String> deltas = new java.util.concurrent.CopyOnWriteArrayList<>();
        RagAnswer answer = pipeline().run(RagQuery.anonymous("When is settlement?"), RagPipeline.Strategy.BASIC, deltas::add);
        assertThat(deltas).containsExactly("grounded ", "answer");
        assertThat(answer.response()).isEqualTo(String.join("", deltas));

        evidence(List.of(), List.of());
        List<String> none = new java.util.concurrent.CopyOnWriteArrayList<>();
        RagAnswer abstention = pipeline().run(RagQuery.anonymous("unknown"), RagPipeline.Strategy.BASIC, none::add);
        assertThat(abstention.status()).isEqualTo(RagStatus.NO_EVIDENCE);
        assertThat(none).as("no model call, nothing streamed").isEmpty();
    }

    /** Retrieval only (ADR-0005 §7): the same evidence as an answer, and no generation call. */
    @Test
    void retrievalOnlySelectsTheSameEvidenceWithoutAModelCall() throws Exception {
        evidence(List.of(ContextBuilderTest.chunk("payments", 4, "Settlement runs at 18:00 UTC.", 0.1)),
                List.of(ContextBuilderTest.chunk("payments", 5, "Chargebacks follow scheme rules.", null)));
        RagRetrieval retrieval = pipeline().retrieve(RagQuery.anonymous("When is settlement?"), RagPipeline.Strategy.ENHANCED);
        assertThat(retrieval.strategyId()).isEqualTo("enhanced-v1");
        assertThat(retrieval.evidence()).extracting(i -> i.kind().name()).containsExactly("MATCH", "ADJACENT");
        org.mockito.Mockito.verifyNoInteractions(chat);
    }

    @Test
    void basicUsesNoAdjacencyAndPromptsAreByteIdenticalAcrossRuns() throws Exception {
        evidence(List.of(ContextBuilderTest.chunk("a", 1, "alpha", 0.1), ContextBuilderTest.chunk("b", 2, "beta", 0.2)), List.of());
        RagPipeline pipeline = pipeline();
        pipeline.run("q", RagPipeline.Strategy.BASIC);
        pipeline.run("q", RagPipeline.Strategy.BASIC);
        ArgumentCaptor<Prompt> prompts = ArgumentCaptor.forClass(Prompt.class);
        verify(chat, times(2)).stream(prompts.capture());
        assertThat(prompts.getAllValues().get(0).getContents()).isEqualTo(prompts.getAllValues().get(1).getContents());
        verify(retrieval, times(2)).retrieveEvidence(any(float[].class), anyInt(), anyDouble(), org.mockito.ArgumentMatchers.eq(0), any(RetrievalScope.class));
    }

    @Test
    void noEvidenceIsADeterministicAbstentionWithoutAModelCall() throws Exception {
        evidence(List.of(), List.of());
        RagAnswer answer = pipeline().run("anything", RagPipeline.Strategy.ENHANCED);
        assertThat(answer.status()).isEqualTo(RagStatus.NO_EVIDENCE);
        assertThat(answer.response()).isEqualTo(RagPipeline.NO_EVIDENCE_RESPONSE).doesNotContain("anything");
        assertThat(answer.evidence()).isEmpty();
        verifyNoInteractions(chat);
    }

    @Test
    void aBlankQueryIsInvalidAndCallsNothing() throws Exception {
        RagPipeline pipeline = pipeline();
        assertThat(code(() -> pipeline.run("  ", RagPipeline.Strategy.BASIC))).isEqualTo(RagErrorCode.INVALID_REQUEST);
        verifyNoInteractions(chat, embedding, retrieval);
    }

    @Test
    void everyTechnicalFailureIsClassifiedAndNeverReachesTheModel() throws Exception {
        evidence(List.of(ContextBuilderTest.chunk("a", 1, "alpha", 0.1)), List.of());
        RagPipeline pipeline = pipeline();

        doThrow(new IOException("HTTP 500 from provider")).when(embedding).generateEmbedding(anyString());
        assertThat(code(() -> pipeline.run("q", RagPipeline.Strategy.BASIC))).isEqualTo(RagErrorCode.EMBEDDING_FAILURE);
        doThrow(new SocketTimeoutException("read timed out")).when(embedding).generateEmbedding(anyString());
        assertThat(code(() -> pipeline.run("q", RagPipeline.Strategy.BASIC))).isEqualTo(RagErrorCode.PROVIDER_TIMEOUT);
        float[] scaled = unit(1);
        scaled[1] = 2f;
        doReturn(scaled).when(embedding).generateEmbedding(anyString());
        assertThat(code(() -> pipeline.run("q", RagPipeline.Strategy.BASIC))).as("not unit norm").isEqualTo(RagErrorCode.EMBEDDING_FAILURE);
        doReturn(new float[768]).when(embedding).generateEmbedding(anyString());
        assertThat(code(() -> pipeline.run("q", RagPipeline.Strategy.BASIC))).as("wrong dimension").isEqualTo(RagErrorCode.EMBEDDING_FAILURE);

        doReturn(unit(3)).when(embedding).generateEmbedding(anyString());
        List<Object[]> retrievalFailures = List.of(
                new Object[] {new CannotGetJdbcConnectionException("no connection"), RagErrorCode.DATABASE_UNAVAILABLE},
                new Object[] {new CannotCreateTransactionException("begin failed"), RagErrorCode.DATABASE_UNAVAILABLE},
                new Object[] {new DataAccessResourceFailureException("socket closed"), RagErrorCode.DATABASE_UNAVAILABLE},
                new Object[] {new BadSqlGrammarException("q", "SELECT", new SQLException("permission denied")), RagErrorCode.RETRIEVAL_FAILURE},
                new Object[] {new ChunkRetrievalService.RetrievalUnavailableException("index missing"), RagErrorCode.RETRIEVAL_FAILURE},
                new Object[] {new ChunkRetrievalService.RetrievalConsistencyException("stage mismatch"), RagErrorCode.RETRIEVAL_FAILURE},
                new Object[] {new IllegalArgumentException("window"), RagErrorCode.INVALID_CONFIGURATION});
        for (Object[] failure : retrievalFailures) {
            doThrow((RuntimeException) failure[0]).when(retrieval).retrieveEvidence(any(float[].class), anyInt(), anyDouble(), anyInt(), any(RetrievalScope.class));
            assertThat(code(() -> pipeline.run("q", RagPipeline.Strategy.ENHANCED))).as(failure[0].toString()).isEqualTo(failure[1]);
        }
        verifyNoInteractions(chat);

        evidence(List.of(ContextBuilderTest.chunk("a", 1, "alpha", 0.1)), List.of());
        when(chat.stream(any(Prompt.class))).thenReturn(Flux.error(new IllegalStateException("429 quota")));
        assertThat(code(() -> pipeline.run("q", RagPipeline.Strategy.BASIC))).isEqualTo(RagErrorCode.PROVIDER_UNAVAILABLE);
    }

    @Test
    void aSlowModelIsAbandonedWithinTheTimeoutPlusOneSecond() throws Exception {
        evidence(List.of(ContextBuilderTest.chunk("a", 1, "alpha", 0.1)), List.of());
        when(chat.stream(any(Prompt.class))).thenAnswer(inv -> {
            Thread.sleep(10_000); // a provider that hangs (slow stub)
            return Flux.just(response("too late"));
        });
        RagPipeline pipeline = pipeline();
        long start = System.nanoTime();
        assertThat(code(() -> pipeline.run("q", RagPipeline.Strategy.BASIC))).isEqualTo(RagErrorCode.PROVIDER_TIMEOUT);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertThat(elapsedMs).isGreaterThanOrEqualTo(providerProperties.getGenerationTimeout().toMillis() - 50)
                .isLessThan(providerProperties.getGenerationTimeout().toMillis() + 1000);
    }

    @Test
    void aSlowQueryEmbeddingIsAbandonedWithinTheTimeoutPlusOneSecond() throws Exception {
        org.mockito.Mockito.doAnswer(inv -> {
            Thread.sleep(10_000);
            return unit(1);
        }).when(embedding).generateEmbedding(anyString());
        RagPipeline pipeline = pipeline();
        long start = System.nanoTime();
        assertThat(code(() -> pipeline.run("q", RagPipeline.Strategy.BASIC))).isEqualTo(RagErrorCode.PROVIDER_TIMEOUT);
        assertThat((System.nanoTime() - start) / 1_000_000)
                .isLessThan(providerProperties.getQueryEmbeddingTimeout().toMillis() + 1000);
        verifyNoInteractions(retrieval, chat);
    }

    @Test
    void consecutiveProviderFailuresOpenTheCircuitAndATrialCallClosesIt() throws Exception {
        RagPipeline pipeline = pipeline();
        doThrow(new IOException("unavailable")).when(embedding).generateEmbedding(anyString());
        for (int i = 0; i < 3; i++) {
            assertThat(code(() -> pipeline.run("q", RagPipeline.Strategy.BASIC))).isEqualTo(RagErrorCode.EMBEDDING_FAILURE);
        }
        verify(embedding, times(3)).generateEmbedding(anyString());

        assertThat(code(() -> pipeline.run("q", RagPipeline.Strategy.BASIC))).as("open: fail fast").isEqualTo(RagErrorCode.PROVIDER_UNAVAILABLE);
        verify(embedding, times(3)).generateEmbedding(anyString());

        now.set(now.get().plusSeconds(31));
        doReturn(unit(2)).when(embedding).generateEmbedding(anyString());
        evidence(List.of(), List.of());
        assertThat(pipeline.run("q", RagPipeline.Strategy.BASIC).status()).as("half-open trial succeeds").isEqualTo(RagStatus.NO_EVIDENCE);
        assertThat(pipeline.run("q", RagPipeline.Strategy.BASIC).status()).as("closed again").isEqualTo(RagStatus.NO_EVIDENCE);
        verify(chat, never()).stream(any(Prompt.class));
    }

    // ------------------------------------------------------------------ REV-B2B-04: end-to-end prompt budget

    @Test
    void theFullPromptStaysWithinTheEndToEndBudgetForALongQuery() throws Exception {
        maxPromptTokens = 1200;
        answerTokens = 300;
        evidence(List.of(ContextBuilderTest.chunk("a", 1, "alpha ".repeat(600), 0.1),
                ContextBuilderTest.chunk("b", 2, "beta ".repeat(600), 0.2)), List.of());
        String query = "q".repeat(2000); // ~500 estimated tokens

        RagAnswer answer = pipeline().run(query, RagPipeline.Strategy.BASIC);

        ArgumentCaptor<Prompt> prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(chat).stream(prompt.capture());
        String system = prompt.getValue().getInstructions().get(0).getText();
        String user = prompt.getValue().getInstructions().get(1).getText();
        assertThat(user).isEqualTo(query);
        assertThat(ContextBuilder.estimateTokens(system) + ContextBuilder.estimateTokens(user) + answerTokens)
                .isLessThanOrEqualTo(maxPromptTokens);
        assertThat(answer.evidence()).isNotEmpty();
    }

    @Test
    void aQueryThatLeavesNoRoomForEvidenceIsInvalidAndTheModelIsNotCalled() throws Exception {
        maxPromptTokens = 1200;
        answerTokens = 300;
        evidence(List.of(ContextBuilderTest.chunk("a", 1, "alpha", 0.1)), List.of());
        RagPipeline pipeline = pipeline();
        assertThat(code(() -> pipeline.run("q".repeat(3600), RagPipeline.Strategy.BASIC))).isEqualTo(RagErrorCode.INVALID_REQUEST);
        verifyNoInteractions(chat);
    }

    @Test
    void aMaximumLengthFilenameStillFitsTheMinimumContextBudget() throws Exception {
        maxContextTokens = 64; // 256 characters, the smallest configurable budget
        ChunkResult longName = ContextBuilderTest.chunk("x", 2147483647, "text", 0.1);
        longName.setFilename("n".repeat(500));
        evidence(List.of(longName), List.of());
        RagPipeline pipeline = pipeline();
        // The header shows at most 120 filename characters, so this still fits: the evidence is admitted.
        assertThat(pipeline.run("q", RagPipeline.Strategy.BASIC).status()).isEqualTo(RagStatus.ANSWERED);
    }
}
