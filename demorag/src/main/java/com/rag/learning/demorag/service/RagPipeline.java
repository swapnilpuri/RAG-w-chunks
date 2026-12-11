package com.rag.learning.demorag.service;

import com.rag.learning.db.contract.EmbeddingValidationException;
import com.rag.learning.db.contract.EmbeddingVectors;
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

import java.util.List;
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

    public RagPipeline(ChatModel chatModel, EmbeddingService embeddingService, ChunkRetrievalService retrieval,
                       RetrievalProperties retrievalProperties, ProviderProperties providerProperties,
                       PromptAssembler promptAssembler, ProviderGateway gateway) {
        this.chatModel = chatModel;
        this.embeddingService = embeddingService;
        this.retrieval = retrieval;
        this.retrievalProperties = retrievalProperties;
        this.providerProperties = providerProperties;
        this.promptAssembler = promptAssembler;
        this.gateway = gateway;
    }

    public RagAnswer run(String query, Strategy strategy) {
        if (query == null || query.isBlank()) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "The query must not be blank.");
        }
        float[] queryVector = embedQuery(query);
        int window = strategy == Strategy.ENHANCED && retrievalProperties.isFetchAdjacentChunks()
                ? retrievalProperties.getAdjacentChunkCount() : 0;
        ChunkRetrievalService.Evidence evidence = retrieve(queryVector, window);
        log.info("Retrieval ({}): path={}, fallbackReason={}, {} match(es), {} adjacent", strategy.id(),
                evidence.outcome().path(), evidence.outcome().fallbackReason(), evidence.matched().size(),
                evidence.adjacent().size());
        if (evidence.matched().isEmpty()) {
            return new RagAnswer(RagStatus.NO_EVIDENCE, NO_EVIDENCE_RESPONSE, strategy.id(), List.of(),
                    evidence.outcome().path(), evidence.outcome().fallbackReason());
        }
        PromptAssembler.Assembly assembly = promptAssembler.assemble(query, evidence.matched(), evidence.adjacent());
        ContextBuilder.Context context = assembly.context();
        PromptAssembler.Budget budget = assembly.budget();
        log.info("Context ({}): {} item(s), ~{} tokens, {} match(es) and {} adjacent omitted by the budget{}; "
                        + "prompt ~{} input + {} answer of {} estimated tokens", strategy.id(), context.items().size(),
                context.estimatedTokens(), context.omittedMatches(), context.omittedAdjacent(),
                context.truncated() ? ", best match truncated" : "", budget.inputTokens(), budget.answerTokens(),
                budget.maxPromptTokens());
        String response = generate(assembly.prompt());
        return new RagAnswer(RagStatus.ANSWERED, response, strategy.id(), context.items(),
                evidence.outcome().path(), evidence.outcome().fallbackReason());
    }

    private float[] embedQuery(String query) {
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

    private ChunkRetrievalService.Evidence retrieve(float[] queryVector, int window) {
        try {
            return retrieval.retrieveEvidence(queryVector, retrievalProperties.getTopK(),
                    retrievalProperties.getSimilarityThreshold(), window);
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

    private String generate(Prompt prompt) {
        String text;
        try {
            text = gateway.call("generation", providerProperties.getGenerationTimeout(), () -> Objects.requireNonNull(
                    Flux.from(chatModel.stream(prompt))
                            .map(RagPipeline::text)
                            .reduce("", String::concat)
                            .block(), "the model returned no response"));
        } catch (ProviderGateway.ProviderFailure e) {
            throw new RagPipelineException(RagErrorCode.PROVIDER_UNAVAILABLE, "The model provider failed.", e.getCause());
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
