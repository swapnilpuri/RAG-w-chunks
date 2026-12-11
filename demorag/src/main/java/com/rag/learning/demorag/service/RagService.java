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

    public RagAnswer answer(String query) {
        return pipeline.run(query, RagPipeline.Strategy.BASIC);
    }

    /** The response text (an answer or the deterministic abstention). */
    public String generateResponse(String query) {
        return answer(query).response();
    }
}
