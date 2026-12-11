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

    public RagAnswer answer(String query) {
        return pipeline.run(query, RagPipeline.Strategy.ENHANCED);
    }

    /** The response text (an answer or the deterministic abstention). */
    public String generateResponse(String query) {
        return answer(query).response();
    }
}
