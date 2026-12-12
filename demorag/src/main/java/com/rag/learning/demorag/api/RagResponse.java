package com.rag.learning.demorag.api;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Map;

/**
 * Successful /api/rag/v1 response (DEF-019, HD-06). The four original fields ({@code query},
 * {@code response}, {@code processingTimeMs}, {@code service}) and {@code features} (ask-enhanced only) keep
 * their names and types; {@code status}, {@code strategyId}, {@code correlationId} and {@code sources} are
 * additive. Errors use {@link org.springframework.http.ProblemDetail} with {@code errorCode}
 * (docs/api/rag-v1.openapi.yaml). {@code traceId} (M3.1, additive) names the execution trace (W3C trace id).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RagResponse(String query, String response, long processingTimeMs, String service,
                          Map<String, Boolean> features, RagStatus status, String strategyId, String correlationId,
                          List<RagSource> sources, String traceId) {

    /** Without a trace id (M1–M2 shape). */
    public RagResponse(String query, String response, long processingTimeMs, String service, Map<String, Boolean> features,
                       RagStatus status, String strategyId, String correlationId, List<RagSource> sources) {
        this(query, response, processingTimeMs, service, features, status, strategyId, correlationId, sources, null);
    }
}
