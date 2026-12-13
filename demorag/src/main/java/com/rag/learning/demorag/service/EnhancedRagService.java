package com.rag.learning.demorag.service;

import org.springframework.stereotype.Service;

/**
 * The Enhanced RAG strategy: matched chunks first, then their adjacent chunks within the token budget
 * (DEF-015), fetched with one statement (PERF-002), through the shared pipeline (Batch 2B).
 */
@Service
public class EnhancedRagService {

    private final RagPipeline pipeline;

    public EnhancedRagService(RagPipeline pipeline) {
        this.pipeline = pipeline;
    }

    /** A question of the anonymous principal over the open knowledge bases (development and tests). */
    public RagAnswer answer(String query) {
        return answer(RagQuery.anonymous(query));
    }

    /** A question within the access scope of its subject (ADR-0007). */
    public RagAnswer answer(RagQuery query) {
        return pipeline.run(query, RagPipeline.Strategy.ENHANCED);
    }

    /** {@link #answer(RagQuery)}, passing generated text deltas to {@code onToken} as they arrive (FR-CHAT-005). */
    public RagAnswer answer(RagQuery query, java.util.function.Consumer<String> onToken) {
        return pipeline.run(query, RagPipeline.Strategy.ENHANCED, onToken);
    }

    /** Retrieval only: the evidence this strategy would place in the prompt, without a model call. */
    public RagRetrieval retrieve(RagQuery query) {
        return pipeline.retrieve(query, RagPipeline.Strategy.ENHANCED);
    }

    /** The response text (an answer or the deterministic abstention). */
    public String generateResponse(String query) {
        return answer(query).response();
    }
}
