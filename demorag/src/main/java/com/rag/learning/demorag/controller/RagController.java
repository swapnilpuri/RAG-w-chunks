package com.rag.learning.demorag.controller;

import com.rag.learning.demorag.access.Subjects;
import com.rag.learning.demorag.service.RagQuery;
import com.rag.learning.demorag.trace.ExecutionTrace;
import com.rag.learning.demorag.trace.QueryMetrics;
import com.rag.learning.demorag.trace.TraceContextFilter;
import com.rag.learning.demorag.trace.TraceParent;
import com.rag.learning.demorag.trace.TraceRecorder;
import com.rag.learning.demorag.trace.TraceWriter;
import java.time.Instant;
import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.api.RagResponse;
import com.rag.learning.demorag.api.RagSource;
import com.rag.learning.demorag.config.CorrelationIdFilter;
import com.rag.learning.demorag.config.RetrievalProperties;
import com.rag.learning.demorag.service.ContextBuilder;
import com.rag.learning.demorag.service.EnhancedRagService;
import com.rag.learning.demorag.service.RagAnswer;
import com.rag.learning.demorag.service.RagService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * /api/rag/v1 (HD-06; Batch 2B, DEF-019). Existing routes and fields are unchanged; additive fields are
 * documented in docs/api/rag-v1.openapi.yaml. Validation happens before any downstream call: a missing or
 * blank query, or one longer than {@value #MAX_QUERY_LENGTH} characters, is a 400 INVALID_REQUEST (the GET
 * default query "What is RAG?" is retired). Errors are RFC 7807 problem details ({@link RagExceptionHandler}).
 */
@RestController
@RequestMapping("/api/rag/v1")
@Slf4j
public class RagController {

    public static final int MAX_QUERY_LENGTH = 4000;

    private final RagService ragService;
    private final EnhancedRagService enhancedRagService;
    private final TraceWriter traceWriter;
    private final QueryMetrics metrics;
    /** The ask-enhanced feature flags, derived once from the effective configuration (REV-B2B-07). */
    private final Map<String, Boolean> enhancedFeatures;

    public RagController(RagService ragService, EnhancedRagService enhancedRagService,
                         RetrievalProperties retrievalProperties, TraceWriter traceWriter, QueryMetrics metrics) {
        this.ragService = ragService;
        this.enhancedRagService = enhancedRagService;
        this.traceWriter = traceWriter;
        this.metrics = metrics;
        this.enhancedFeatures = enhancedFeatures(retrievalProperties);
    }

    /**
     * The ask-enhanced {@code features} object (DEF-019, REV-B2B-07). The field names and types are unchanged
     * for compatibility; the values describe what the Enhanced strategy actually does with the effective
     * configuration instead of being constants:
     * <ul>
     *   <li>{@code adjacentChunks}: neighbouring chunks of each match are fetched, that is
     *       {@code rag.retrieval.fetch-adjacent-chunks=true} and {@code rag.retrieval.adjacent-chunk-count > 0};</li>
     *   <li>{@code deduplication}: adjacent chunks that repeat a match or each other are dropped by the context
     *       builder; this step only acts on adjacent chunks, so it is reported with {@code adjacentChunks};</li>
     *   <li>{@code contextOptimization}: the context is assembled in deterministic priority order within the
     *       end-to-end prompt budget; this is always applied.</li>
     * </ul>
     */
    static Map<String, Boolean> enhancedFeatures(RetrievalProperties retrieval) {
        boolean adjacent = retrieval.isFetchAdjacentChunks() && retrieval.getAdjacentChunkCount() > 0;
        Map<String, Boolean> features = new LinkedHashMap<>();
        features.put("adjacentChunks", adjacent);
        features.put("contextOptimization", true);
        features.put("deduplication", adjacent);
        return Collections.unmodifiableMap(features);
    }

    /** {@code kb} (repeatable) narrows the scope to these readable knowledge bases (M3.2, additive). */
    @GetMapping("/ask")
    public ResponseEntity<RagResponse> askDocument(@RequestParam(value = "query", required = false) String query,
                                                   @RequestParam(value = "kb", required = false) List<String> kb,
                                                   HttpServletRequest request) {
        return ask(query, kb, "basic", null, ragService::answer, request);
    }

    @GetMapping("/ask-enhanced")
    public ResponseEntity<RagResponse> askDocumentEnhanced(@RequestParam(value = "query", required = false) String query,
                                                           @RequestParam(value = "kb", required = false) List<String> kb,
                                                           HttpServletRequest request) {
        return ask(query, kb, "enhanced", enhancedFeatures, enhancedRagService::answer, request);
    }

    /**
     * POST {query, enhanced?, knowledgeBaseIds?}; {@code enhanced} may be a JSON boolean or the string "true";
     * {@code knowledgeBaseIds} (M3.2, additive) is an array of knowledge-base ids.
     */
    @PostMapping("/ask")
    public ResponseEntity<RagResponse> askDocumentPost(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        boolean enhanced = Boolean.parseBoolean(String.valueOf(body.getOrDefault("enhanced", "false")));
        Object rawQuery = body.get("query");
        if (rawQuery != null && !(rawQuery instanceof String)) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "The query must be a string.");
        }
        List<String> kbs = knowledgeBaseIds(body.get("knowledgeBaseIds"));
        return enhanced
                ? ask((String) rawQuery, kbs, "enhanced", null, enhancedRagService::answer, request)
                : ask((String) rawQuery, kbs, "basic", null, ragService::answer, request);
    }

    static final int MAX_REQUESTED_KNOWLEDGE_BASES = 50;

    static List<String> knowledgeBaseIds(Object raw) {
        if (raw == null) {
            return List.of();
        }
        if (!(raw instanceof List<?> list) || list.size() > MAX_REQUESTED_KNOWLEDGE_BASES
                || !list.stream().allMatch(v -> v instanceof String)) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST,
                    "knowledgeBaseIds must be an array of at most " + MAX_REQUESTED_KNOWLEDGE_BASES + " strings.");
        }
        return list.stream().map(String.class::cast).toList();
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health() {
        Map<String, Object> health = new HashMap<>();
        health.put("status", "UP");
        health.put("service", "RAG");
        health.put("chunkedMode", true);
        health.put("enhancedAvailable", enhancedRagService != null);
        return ResponseEntity.ok(health);
    }

    private ResponseEntity<RagResponse> ask(String query, List<String> kbs, String service, Map<String, Boolean> features,
                                            Function<RagQuery, RagAnswer> strategy, HttpServletRequest request) {
        validate(query);
        if (kbs != null && kbs.size() > MAX_REQUESTED_KNOWLEDGE_BASES) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST,
                    "At most " + MAX_REQUESTED_KNOWLEDGE_BASES + " knowledge bases may be requested.");
        }
        Instant startedAt = Instant.now();
        TraceParent traceContext = TraceContextFilter.of(request);
        boolean traced = traceWriter.sampled();
        // Stages are always recorded (they feed the stage-latency metric); only sampled requests store a trace.
        TraceRecorder recorder = TraceRecorder.startingNow();
        String subject = Subjects.of(request);
        long start = System.nanoTime();
        RagAnswer answer;
        try {
            answer = strategy.apply(new RagQuery(query, subject, kbs, recorder));
        } catch (RagPipelineException e) {
            metrics.record(service, "ERROR", e.code().name(), System.nanoTime() - start, recorder.steps());
            if (traced) {
                traceWriter.submit(() -> trace(traceContext, request, subject, service, startedAt, start, query, kbs, recorder,
                        "ERROR", e.code().name(), null, null, List.of()));
            }
            throw e;
        } catch (RuntimeException e) {
            // Mapped to INTERNAL_ERROR by RagExceptionHandler; counted the same way.
            metrics.record(service, "ERROR", RagErrorCode.INTERNAL_ERROR.name(), System.nanoTime() - start, recorder.steps());
            if (traced) {
                traceWriter.submit(() -> trace(traceContext, request, subject, service, startedAt, start, query, kbs, recorder,
                        "ERROR", RagErrorCode.INTERNAL_ERROR.name(), null, null, List.of()));
            }
            throw e;
        }
        long elapsed = System.nanoTime() - start;
        long millis = elapsed / 1_000_000;
        metrics.record(service, answer.status().name(), null, elapsed, recorder.steps());
        log.info("Query answered by {} in {} ms: status={}, {} source(s)", answer.strategyId(), millis, answer.status(),
                answer.evidence().size());
        if (traced) {
            traceWriter.submit(() -> trace(traceContext, request, subject, service, startedAt, start, query, kbs, recorder,
                    answer.status().name(), null, answer.strategyId(), answer.response(),
                    answer.evidence().stream().map(i -> i.chunk().getId()).filter(java.util.Objects::nonNull).toList()));
        }
        return ResponseEntity.ok(new RagResponse(query, answer.response(), millis, service, features, answer.status(),
                answer.strategyId(), CorrelationIdFilter.of(request), sources(answer.evidence()),
                traced ? traceContext.traceId() : null));
    }

    private static ExecutionTrace trace(TraceParent context, HttpServletRequest request, String subject, String service,
                                        Instant startedAt, long startNanos, String query, List<String> kbs,
                                        TraceRecorder recorder, String status, String errorCode, String strategyId,
                                        String answer, List<String> sourceChunkIds) {
        int duration = (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - startNanos) / 1_000_000);
        return new ExecutionTrace(context.traceId(), CorrelationIdFilter.of(request), subject, "ask-" + service,
                strategyId, null, null, null, status, errorCode, startedAt, duration, null, null, null, null,
                query, kbs, answer, sourceChunkIds, recorder.steps());
    }

    static void validate(String query) {
        if (query == null) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "The query parameter is required.");
        }
        if (query.isBlank()) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "Query cannot be empty");
        }
        if (query.length() > MAX_QUERY_LENGTH) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST,
                    "The query must be at most " + MAX_QUERY_LENGTH + " characters.");
        }
    }

    static List<RagSource> sources(List<ContextBuilder.Item> items) {
        return items.stream().map(item -> new RagSource(item.position(), item.kind().name(), item.rank(),
                item.chunk().getDocumentId(), item.chunk().getFilename(), item.chunk().getFileType(),
                item.chunk().getChunkIndex(), item.kind() == ContextBuilder.Kind.MATCH && item.chunk().getDistance() != null
                        ? item.chunk().getSimilarity() : null)).toList();
    }
}
