package com.rag.learning.demorag.service;

import java.util.List;

/**
 * Result of a retrieval-only run (ADR-0005 §7): the evidence the context builder selected, in prompt order,
 * without a model call. Empty evidence means nothing met the retrieval criteria.
 */
public record RagRetrieval(String strategyId, List<ContextBuilder.Item> evidence,
                           ChunkRetrievalService.SearchPath retrievalPath, String fallbackReason) {

    public RagRetrieval {
        evidence = evidence == null ? List.of() : List.copyOf(evidence);
    }
}
