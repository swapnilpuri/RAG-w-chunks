package com.rag.learning.demorag.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * One piece of evidence of a retrieval-only run (M3.1, ADR-0005 §7): a {@link RagSource} with its knowledge base
 * and stored text, in prompt order. Only evidence inside the caller's scope is ever returned.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RagEvidence(int position, String kind, Integer rank, String chunkId, String documentId, String filename,
                          String fileType, int chunkIndex, String knowledgeBaseId, Double similarity, Long sourceStart,
                          Long sourceEnd, String spanStatus, String text) {
}
