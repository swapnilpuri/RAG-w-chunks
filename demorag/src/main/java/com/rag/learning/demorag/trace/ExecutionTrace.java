package com.rag.learning.demorag.trace;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * One request's execution trace before redaction (ADR-0006 §3). {@code query} and {@code answer} are only
 * stored raw with {@link TraceCapture#FULL}; {@code sourceChunkIds} are ids, never content.
 */
public record ExecutionTrace(String traceId, String correlationId, String subject, String endpoint,
                             String strategyConfigId, String embeddingProfileId, String modelConfigId,
                             String promptVersionId, String status, String errorCode, Instant startedAt,
                             int durationMs, Integer inputTokens, Integer outputTokens, BigDecimal cost,
                             String priceVersion, String query, List<String> knowledgeBaseIds, String answer,
                             List<String> sourceChunkIds, List<TraceRecorder.Step> steps) {

    public ExecutionTrace {
        knowledgeBaseIds = knowledgeBaseIds == null ? List.of()
                : knowledgeBaseIds.stream().filter(java.util.Objects::nonNull).toList();
        sourceChunkIds = sourceChunkIds == null ? List.of()
                : sourceChunkIds.stream().filter(java.util.Objects::nonNull).toList();
        steps = steps == null ? List.of() : List.copyOf(steps);
    }
}
