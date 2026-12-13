package com.rag.learning.demorag.service;

import org.springframework.stereotype.Service;

/**
 * The Basic RAG strategy: matched chunks only, through the shared pipeline (Batch 2B). Errors are thrown
 * as classified {@link com.rag.learning.demorag.api.RagPipelineException}s; no model call is made for an
 * abstention or an error.
 */
@Service
public class RagService {

    private final RagPipeline pipeline;

    public RagService(RagPipeline pipeline) {
        this.pipeline = pipeline;
    }

    /** A question of the anonymous principal over the open knowledge bases (development and tests). */
    public RagAnswer answer(String query) {
        return answer(RagQuery.anonymous(query));
    }

    /** A question within the access scope of its subject (ADR-0007). */
    public RagAnswer answer(RagQuery query) {
        return pipeline.run(query, RagPipeline.Strategy.BASIC);
    }

    /** {@link #answer(RagQuery)}, passing generated text deltas to {@code onToken} as they arrive (FR-CHAT-005). */
    public RagAnswer answer(RagQuery query, java.util.function.Consumer<String> onToken) {
        return pipeline.run(query, RagPipeline.Strategy.BASIC, onToken);
    }

    /** Retrieval only: the evidence this strategy would place in the prompt, without a model call. */
    public RagRetrieval retrieve(RagQuery query) {
        return pipeline.retrieve(query, RagPipeline.Strategy.BASIC);
    }

    /** The response text (an answer or the deterministic abstention). */
    public String generateResponse(String query) {
        return answer(query).response();
    }
}
