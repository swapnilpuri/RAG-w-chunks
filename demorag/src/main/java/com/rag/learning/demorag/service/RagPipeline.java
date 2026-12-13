package com.rag.learning.demorag.service;

import com.rag.learning.db.contract.EmbeddingValidationException;
import com.rag.learning.db.contract.EmbeddingVectors;
import com.rag.learning.demorag.access.AccessScopeResolver;
import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.api.RagStatus;
import com.rag.learning.demorag.config.ProviderProperties;
import com.rag.learning.demorag.config.RetrievalProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.CannotCreateTransactionException;
import reactor.core.publisher.Flux;

import com.rag.learning.demorag.trace.TraceRecorder;
import com.rag.learning.demorag.usage.BudgetGuard;
import org.slf4j.MDC;
import org.springframework.ai.chat.metadata.Usage;
import java.util.concurrent.atomic.AtomicReference;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The RAG flow shared by the Basic and Enhanced strategies (Batch 2B: DEF-013..DEF-018, PERF-002, PERF-004,
 * HD-06).
 *
 * <ol>
 *   <li>Query embedding through {@link ProviderGateway} (timeout, circuit breaker), then unit-norm and
 *       contract validation (DEF-017, AC-M1.3-07): an invalid vector is EMBEDDING_FAILURE, never adjusted.</li>
 *   <li>Retrieval of READY evidence in one snapshot: threshold and top-K on the exact cosine similarity,
 *       adjacent chunks (Enhanced) with one statement.</li>
 *   <li>No match: the deterministic abstention, {@link RagStatus#NO_EVIDENCE}, with no model call.</li>
 *   <li>Prompt from {@link PromptAssembler}: end-to-end budget (instructions, query, evidence headers,
 *       delimiters and text, answer allocation; REV-B2B-04), context from the shared {@link ContextBuilder}
 *       within the remaining capacity, rendering by {@link PromptRenderer}. Evidence that cannot fit is a
 *       classified error before any model call. Then generation through the gateway.</li>
 * </ol>
 * Every failure is a {@link RagPipelineException} with one of the HD-06 codes; the model is never asked to
 * phrase an error or an abstention (DEF-013, DEF-014, AC-M1.3-02), and the raw query is never embedded in
 * instructions.
 */
@Service
@Slf4j
public class RagPipeline {

    /** The abstention returned when no chunk meets the retrieval criteria (no model call). */
    public static final String NO_EVIDENCE_RESPONSE =
            "I could not find information relevant to this question in the ingested documents.";

    /** The two strategies; only the adjacency differs. */
    public enum Strategy {
        BASIC("basic-v1"),
        ENHANCED("enhanced-v1");

        private final String id;

        Strategy(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }
    }

    private final ChatModel chatModel;
    private final EmbeddingService embeddingService;
    private final ChunkRetrievalService retrieval;
    private final RetrievalProperties retrievalProperties;
    private final ProviderProperties providerProperties;
    private final PromptAssembler promptAssembler;
    private final ProviderGateway gateway;
    private final AccessScopeResolver scopeResolver;
    private final BudgetGuard usageBudget;

    public RagPipeline(ChatModel chatModel, EmbeddingService embeddingService, ChunkRetrievalService retrieval,
                       RetrievalProperties retrievalProperties, ProviderProperties providerProperties,
                       PromptAssembler promptAssembler, ProviderGateway gateway, AccessScopeResolver scopeResolver,
                       BudgetGuard usageBudget) {
        this.chatModel = chatModel;
        this.embeddingService = embeddingService;
        this.retrieval = retrieval;
        this.retrievalProperties = retrievalProperties;
        this.providerProperties = providerProperties;
        this.promptAssembler = promptAssembler;
        this.gateway = gateway;
        this.scopeResolver = scopeResolver;
        this.usageBudget = usageBudget;
    }

    /** A question of the anonymous principal over the open knowledge bases (development and tests). */
    public RagAnswer run(String query, Strategy strategy) {
        return run(RagQuery.anonymous(query), strategy);
    }

    /**
     * Answers within the access scope of the query's subject (ADR-0007): the scope is resolved before any
     * provider call and every retrieval statement filters on it, so content outside it never reaches ranking,
     * the context, citations or the prompt.
     */
    public RagAnswer run(RagQuery request, Strategy strategy) {
        return run(request, strategy, null);
    }

    /**
     * {@link #run(RagQuery, Strategy)}, passing each generated text delta to {@code onToken} as the provider
     * streams it (FR-CHAT-005, ADR-0004 §5), on the gateway's thread, inside its timeout and circuit breaker.
     * {@code onToken} must not throw; nothing is passed for an abstention (no model call).
     */
    public RagAnswer run(RagQuery request, Strategy strategy, java.util.function.Consumer<String> onToken) {
        Prepared prepared = prepare(request, strategy);
        ChunkRetrievalService.Evidence evidence = prepared.evidence();
        if (prepared.assembly() == null) {
            return new RagAnswer(RagStatus.NO_EVIDENCE, NO_EVIDENCE_RESPONSE, strategy.id(), List.of(),
                    evidence.outcome().path(), evidence.outcome().fallbackReason());
        }
        PromptAssembler.Assembly assembly = prepared.assembly();
        PromptAssembler.Budget budget = assembly.budget();
        long t = System.nanoTime();
        String response = generate(assembly.prompt(), request.subject(), budget.inputTokens(), budget.answerTokens(), onToken);
        request.recorder().step("generate", t, Map.of("answerLength", response.length()));
        return new RagAnswer(RagStatus.ANSWERED, response, strategy.id(), assembly.context().items(),
                evidence.outcome().path(), evidence.outcome().fallbackReason());
    }

    /**
     * Retrieval-only mode (ADR-0005 §7): the same embedding, scope, retrieval and context selection as
     * {@link #run(RagQuery, Strategy)}, and no generation call. The evidence is what the prompt would contain,
     * in prompt order (empty when nothing meets the retrieval criteria).
     */
    public RagRetrieval retrieve(RagQuery request, Strategy strategy) {
        Prepared prepared = prepare(request, strategy);
        ChunkRetrievalService.Evidence evidence = prepared.evidence();
        return new RagRetrieval(strategy.id(),
                prepared.assembly() == null ? List.of() : prepared.assembly().context().items(),
                evidence.outcome().path(), evidence.outcome().fallbackReason());
    }

    /** The retrieved evidence and, when there is any, the assembled prompt. */
    private record Prepared(ChunkRetrievalService.Evidence evidence, PromptAssembler.Assembly assembly) {
    }

    private Prepared prepare(RagQuery request, Strategy strategy) {
        String query = request.query();
        if (query == null || query.isBlank()) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "The query must not be blank.");
        }
        // The provider gate and the query embedding come first, as before M3.2; the scope is resolved right
        // before retrieval, and every retrieval statement filters on it.
        TraceRecorder trace = request.recorder();
        long t = System.nanoTime();
        float[] queryVector = embedQuery(query, request.subject());
        trace.step("embed", t, Map.of("dimensions", queryVector.length));
        t = System.nanoTime();
        RetrievalScope scope = resolveScope(request);
        trace.step("scope", t, Map.of("knowledgeBaseIds", scope.knowledgeBaseIds()));
        int window = strategy == Strategy.ENHANCED && retrievalProperties.isFetchAdjacentChunks()
                ? retrievalProperties.getAdjacentChunkCount() : 0;
        t = System.nanoTime();
        ChunkRetrievalService.Evidence evidence = retrieve(queryVector, window, scope);
        trace.step("retrieve", t, retrievalDetail(evidence, window));
        log.info("Retrieval ({}): path={}, fallbackReason={}, {} match(es), {} adjacent", strategy.id(),
                evidence.outcome().path(), evidence.outcome().fallbackReason(), evidence.matched().size(),
                evidence.adjacent().size());
        if (evidence.matched().isEmpty()) {
            return new Prepared(evidence, null);
        }
        t = System.nanoTime();
        PromptAssembler.Assembly assembly = promptAssembler.assemble(query, evidence.matched(), evidence.adjacent());
        ContextBuilder.Context context = assembly.context();
        PromptAssembler.Budget budget = assembly.budget();
        Map<String, Object> contextDetail = new LinkedHashMap<>();
        contextDetail.put("items", context.items().stream().map(i -> i.chunk().getId()).toList());
        contextDetail.put("estimatedTokens", context.estimatedTokens());
        contextDetail.put("omittedMatches", context.omittedMatches());
        contextDetail.put("omittedAdjacent", context.omittedAdjacent());
        contextDetail.put("truncated", context.truncated());
        contextDetail.put("inputTokens", budget.inputTokens());
        contextDetail.put("answerTokens", budget.answerTokens());
        trace.step("context", t, contextDetail);
        log.info("Context ({}): {} item(s), ~{} tokens, {} match(es) and {} adjacent omitted by the budget{}; "
                        + "prompt ~{} input + {} answer of {} estimated tokens", strategy.id(), context.items().size(),
                context.estimatedTokens(), context.omittedMatches(), context.omittedAdjacent(),
                context.truncated() ? ", best match truncated" : "", budget.inputTokens(), budget.answerTokens(),
                budget.maxPromptTokens());
        return new Prepared(evidence, assembly);
    }

    /**
     * The durable budgets (ADR-0009) apply to calls the gateway may send to the cloud provider: with cloud calls
     * disabled (the default) nothing is reserved and the gateway refuses the call. A reservation is kept when the
     * gateway refuses or the call fails afterwards (the provider may have charged it).
     */
    private boolean budgeted() {
        return usageBudget != null && providerProperties.isCloudEnabled();
    }

    private float[] embedQuery(String query, String subject) {
        if (budgeted()) {
            usageBudget.reserveEmbedding(subject, MDC.get("traceId"), BudgetGuard.estimateTokens(query));
        }
        float[] vector;
        try {
            vector = gateway.call("query embedding", providerProperties.getQueryEmbeddingTimeout(),
                    () -> embeddingService.generateEmbedding(query));
        } catch (ProviderGateway.ProviderFailure e) {
            throw new RagPipelineException(RagErrorCode.EMBEDDING_FAILURE, "The query could not be embedded.", e.getCause());
        }
        try {
            EmbeddingVectors.requireUnitNorm(vector);
        } catch (EmbeddingValidationException e) {
            throw new RagPipelineException(RagErrorCode.EMBEDDING_FAILURE,
                    "The embedding provider returned an invalid query embedding (" + e.code() + ").", e);
        }
        return vector;
    }

    /** Ids, similarities and decisions only; never chunk content (ADR-0006 §3). */
    private static Map<String, Object> retrievalDetail(ChunkRetrievalService.Evidence evidence, int window) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("path", String.valueOf(evidence.outcome().path()));
        detail.put("fallbackReason", evidence.outcome().fallbackReason());
        detail.put("candidates", evidence.outcome().rankedCandidates().size());
        List<Map<String, Object>> matched = new java.util.ArrayList<>();
        for (ChunkResult c : evidence.matched()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("chunkId", c.getId());
            m.put("similarity", c.getDistance() == null ? null : c.getSimilarity());
            matched.add(m);
        }
        detail.put("matched", matched);
        detail.put("adjacentWindow", window);
        detail.put("adjacent", evidence.adjacent().stream().map(ChunkResult::getId).toList());
        return detail;
    }

    private RetrievalScope resolveScope(RagQuery request) {
        try {
            return scopeResolver.resolve(request.subject(), request.knowledgeBaseIds());
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException | TransientDataAccessException e) {
            throw new RagPipelineException(RagErrorCode.DATABASE_UNAVAILABLE, "The database is unavailable.", e);
        } catch (DataAccessException e) {
            throw new RagPipelineException(RagErrorCode.RETRIEVAL_FAILURE, "Retrieval failed.", e);
        }
    }

    private ChunkRetrievalService.Evidence retrieve(float[] queryVector, int window, RetrievalScope scope) {
        try {
            return retrieval.retrieveEvidence(queryVector, retrievalProperties.getTopK(),
                    retrievalProperties.getSimilarityThreshold(), window, scope);
        } catch (CannotCreateTransactionException | DataAccessResourceFailureException | TransientDataAccessException e) {
            // DataAccessResourceFailureException includes CannotGetJdbcConnectionException.
            throw new RagPipelineException(RagErrorCode.DATABASE_UNAVAILABLE, "The database is unavailable.", e);
        } catch (DataAccessException | ChunkRetrievalService.RetrievalUnavailableException
                 | ChunkRetrievalService.RetrievalConsistencyException e) {
            throw new RagPipelineException(RagErrorCode.RETRIEVAL_FAILURE, "Retrieval failed.", e);
        } catch (EmbeddingValidationException e) {
            throw new RagPipelineException(RagErrorCode.EMBEDDING_FAILURE, "The query embedding is invalid.", e);
        } catch (IllegalArgumentException e) {
            // Retrieval settings outside the supported range (startup validation normally prevents this).
            throw new RagPipelineException(RagErrorCode.INVALID_CONFIGURATION, "The retrieval settings are invalid.", e);
        }
    }

    private String generate(Prompt prompt, String subject, int estimatedInputTokens, int estimatedOutputTokens,
                            java.util.function.Consumer<String> onToken) {
        BudgetGuard.Reservation reservation = budgeted()
                ? usageBudget.reserveGeneration(subject, MDC.get("traceId"), estimatedInputTokens, estimatedOutputTokens)
                : null;
        AtomicReference<Usage> usage = new AtomicReference<>();
        String text;
        try {
            text = gateway.call("generation", providerProperties.getGenerationTimeout(), () -> Objects.requireNonNull(
                    Flux.from(chatModel.stream(prompt))
                            .doOnNext(r -> {
                                Usage u = r == null || r.getMetadata() == null ? null : r.getMetadata().getUsage();
                                if (u != null && u.getPromptTokens() != null && u.getCompletionTokens() != null
                                        && (u.getPromptTokens() > 0 || u.getCompletionTokens() > 0)) {
                                    usage.set(u); // streaming providers report the cumulative usage last
                                }
                            })
                            .map(RagPipeline::text)
                            .doOnNext(t -> {
                                if (onToken != null && !t.isEmpty()) {
                                    onToken.accept(t);
                                }
                            })
                            .reduce("", String::concat)
                            .block(), "the model returned no response"));
        } catch (ProviderGateway.ProviderFailure e) {
            throw new RagPipelineException(RagErrorCode.PROVIDER_UNAVAILABLE, "The model provider failed.", e.getCause());
        }
        if (reservation != null) {
            Usage u = usage.get();
            usageBudget.settle(reservation, u == null ? null : u.getPromptTokens(), u == null ? null : u.getCompletionTokens());
        }
        return text;
    }

    private static String text(ChatResponse response) {
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            return "";
        }
        String text = response.getResult().getOutput().getText();
        return text == null ? "" : text;
    }
}
