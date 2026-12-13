package com.rag.learning.demorag.api;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Response of {@code POST /api/rag/v1/retrieve} (M3.1, ADR-0005 §7): the evidence a strategy version would place
 * in the prompt, without a model call. {@code status} is RETRIEVED, or NO_EVIDENCE when nothing met the
 * retrieval criteria.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RagRetrieveResponse(String query, String status, String strategy, String strategyConfigId,
                                  String strategyId, String retrievalPath, String fallbackReason, long processingTimeMs,
                                  String correlationId, String traceId, List<RagEvidence> evidence) {
}
