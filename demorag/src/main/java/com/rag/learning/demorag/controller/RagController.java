package com.rag.learning.demorag.controller;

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
    /** The ask-enhanced feature flags, derived once from the effective configuration (REV-B2B-07). */
    private final Map<String, Boolean> enhancedFeatures;

    public RagController(RagService ragService, EnhancedRagService enhancedRagService,
                         RetrievalProperties retrievalProperties) {
        this.ragService = ragService;
        this.enhancedRagService = enhancedRagService;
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

    @GetMapping("/ask")
    public ResponseEntity<RagResponse> askDocument(@RequestParam(value = "query", required = false) String query,
                                                   HttpServletRequest request) {
        return ask(query, "basic", null, ragService::answer, request);
    }

    @GetMapping("/ask-enhanced")
    public ResponseEntity<RagResponse> askDocumentEnhanced(@RequestParam(value = "query", required = false) String query,
                                                           HttpServletRequest request) {
        return ask(query, "enhanced", enhancedFeatures, enhancedRagService::answer, request);
    }

    /** POST {query, enhanced?}; {@code enhanced} may be a JSON boolean or the string "true". */
    @PostMapping("/ask")
    public ResponseEntity<RagResponse> askDocumentPost(@RequestBody Map<String, String> body, HttpServletRequest request) {
        boolean enhanced = Boolean.parseBoolean(body.getOrDefault("enhanced", "false"));
        String query = body.get("query");
        return enhanced
                ? ask(query, "enhanced", null, enhancedRagService::answer, request)
                : ask(query, "basic", null, ragService::answer, request);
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

    private ResponseEntity<RagResponse> ask(String query, String service, Map<String, Boolean> features,
                                            Function<String, RagAnswer> strategy, HttpServletRequest request) {
        validate(query);
        long start = System.nanoTime();
        RagAnswer answer = strategy.apply(query);
        long millis = (System.nanoTime() - start) / 1_000_000;
        log.info("Query answered by {} in {} ms: status={}, {} source(s)", answer.strategyId(), millis, answer.status(),
                answer.evidence().size());
        return ResponseEntity.ok(new RagResponse(query, answer.response(), millis, service, features, answer.status(),
                answer.strategyId(), CorrelationIdFilter.of(request), sources(answer.evidence())));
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
