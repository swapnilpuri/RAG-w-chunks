package com.rag.learning.demorag.service;

import com.rag.learning.demorag.api.RagStatus;

import java.util.List;

/**
 * Result of one RAG request: an answer from evidence, or the deterministic abstention when there is no
 * evidence. {@code evidence} lists what was placed in the prompt, in prompt order (empty for NO_EVIDENCE).
 */
public record RagAnswer(RagStatus status, String response, String strategyId, List<ContextBuilder.Item> evidence,
                        ChunkRetrievalService.SearchPath retrievalPath, String fallbackReason) {
}
