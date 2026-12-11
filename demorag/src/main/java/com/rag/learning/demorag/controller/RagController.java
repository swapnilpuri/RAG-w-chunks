package com.rag.learning.demorag.controller;

import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.api.RagResponse;
import com.rag.learning.demorag.api.RagSource;
import com.rag.learning.demorag.config.CorrelationIdFilter;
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

import java.util.HashMap;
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

    /** The ask-enhanced feature flags, unchanged for compatibility (they describe the Enhanced strategy). */
    static final Map<String, Boolean> ENHANCED_FEATURES = Map.of(
            "adjacentChunks", true, "contextOptimization", true, "deduplication", true);

    private final RagService ragService;
    private final EnhancedRagService enhancedRagService;

    public RagController(RagService ragService, EnhancedRagService enhancedRagService) {
        this.ragService = ragService;
        this.enhancedRagService = enhancedRagService;
    }

    @GetMapping("/ask")
    public ResponseEntity<RagResponse> askDocument(@RequestParam(value = "query", required = false) String query,
                                                   HttpServletRequest request) {
        return ask(query, "basic", null, ragService::answer, request);
    }

    @GetMapping("/ask-enhanced")
    public ResponseEntity<RagResponse> askDocumentEnhanced(@RequestParam(value = "query", required = false) String query,
                                                           HttpServletRequest request) {
        return ask(query, "enhanced", ENHANCED_FEATURES, enhancedRagService::answer, request);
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
