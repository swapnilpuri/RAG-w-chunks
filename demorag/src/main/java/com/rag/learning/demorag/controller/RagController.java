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
import com.rag.learning.core.citation.SourceSpan;
import com.rag.learning.demorag.service.ChunkResult;
import com.rag.learning.demorag.service.ContextBuilder;
import com.rag.learning.demorag.service.RagAnswer;
import com.rag.learning.demorag.service.RagRetrieval;
import com.rag.learning.demorag.api.RagEvidence;
import com.rag.learning.demorag.api.RagRetrieveResponse;
import com.rag.learning.demorag.strategy.BaselineStrategies;
import com.rag.learning.demorag.strategy.StrategyExecutor;
import com.rag.learning.demorag.strategy.StrategyRegistry;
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

/**
 * /api/rag/v1 (HD-06; Batch 2B, DEF-019). Existing routes and fields are unchanged; additive fields are
 * documented in docs/api/rag-v1.openapi.yaml. Validation happens before any downstream call: a missing or
 * blank query, or one longer than {@value #MAX_QUERY_LENGTH} characters, is a 400 INVALID_REQUEST (the GET
 * default query "What is RAG?" is retired). Errors are RFC 7807 problem details ({@link RagExceptionHandler}).
 * Every route runs a registered strategy through {@link StrategyExecutor} (ADR-0005 §5): {@code /ask} the
 * built-in {@code baseline-dense}, {@code /ask-enhanced} {@code baseline-adjacent}, and POST {@code /ask} the one
 * its optional {@code strategy} field names (M3.1, additive).
 */
@RestController
@RequestMapping("/api/rag/v1")
@Slf4j
public class RagController {

    public static final int MAX_QUERY_LENGTH = 4000;

    private final StrategyExecutor executor;
    private final TraceWriter traceWriter;
    private final QueryMetrics metrics;
    /** The ask-enhanced feature flags, derived once from the effective configuration (REV-B2B-07). */
    private final Map<String, Boolean> enhancedFeatures;

    public RagController(StrategyExecutor executor, RetrievalProperties retrievalProperties, TraceWriter traceWriter,
                         QueryMetrics metrics) {
        this.executor = executor;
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
        return ask(query, kb, null, BaselineStrategies.DENSE, request);
    }

    @GetMapping("/ask-enhanced")
    public ResponseEntity<RagResponse> askDocumentEnhanced(@RequestParam(value = "query", required = false) String query,
                                                           @RequestParam(value = "kb", required = false) List<String> kb,
                                                           HttpServletRequest request) {
        return ask(query, kb, enhancedFeatures, BaselineStrategies.ADJACENT, request);
    }

    /**
     * POST {query, enhanced?, knowledgeBaseIds?, strategy?}; {@code enhanced} may be a JSON boolean or the string
     * "true"; {@code knowledgeBaseIds} (M3.2, additive) is an array of knowledge-base ids; {@code strategy}
     * (M3.1, additive) is a registered strategy name or version id, and cannot be combined with
     * {@code enhanced: true}.
     */
    @PostMapping("/ask")
    public ResponseEntity<RagResponse> askDocumentPost(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        boolean enhanced = Boolean.parseBoolean(String.valueOf(body.getOrDefault("enhanced", "false")));
        Object rawQuery = body.get("query");
        if (rawQuery != null && !(rawQuery instanceof String)) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "The query must be a string.");
        }
        List<String> kbs = knowledgeBaseIds(body.get("knowledgeBaseIds"));
        Object rawStrategy = body.get("strategy");
        if (rawStrategy != null && !(rawStrategy instanceof String)) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "The strategy must be a string.");
        }
        if (rawStrategy != null && enhanced) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST,
                    "Use either strategy or enhanced, not both.");
        }
        String strategy = rawStrategy != null ? (String) rawStrategy
                : enhanced ? BaselineStrategies.ADJACENT : BaselineStrategies.DENSE;
        return ask((String) rawQuery, kbs, null, strategy, request);
    }

    /**
     * Retrieval only (M3.1, ADR-0005 §7; WF-012 playground): POST {query, strategy?, knowledgeBaseIds?} returns the
     * evidence the strategy version would place in the prompt, with spans and text, and makes no generation call.
     * The query embedding is a provider call, so the endpoint counts against the question budget like /ask.
     */
    @PostMapping("/retrieve")
    public ResponseEntity<RagRetrieveResponse> retrieve(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        Object rawQuery = body.get("query");
        if (rawQuery != null && !(rawQuery instanceof String)) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "The query must be a string.");
        }
        Object rawStrategy = body.get("strategy");
        if (rawStrategy != null && !(rawStrategy instanceof String)) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "The strategy must be a string.");
        }
        String query = (String) rawQuery;
        List<String> kbs = knowledgeBaseIds(body.get("knowledgeBaseIds"));
        validate(query);
        StrategyRegistry.Entry strategy = executor.resolve(rawStrategy == null ? BaselineStrategies.DENSE : (String) rawStrategy);
        String service = strategy.strategy().service();
        Instant startedAt = Instant.now();
        TraceParent traceContext = TraceContextFilter.of(request);
        boolean traced = traceWriter.sampled();
        TraceRecorder recorder = TraceRecorder.startingNow();
        String subject = Subjects.of(request);
        long start = System.nanoTime();
        RagRetrieval retrieval;
        try {
            retrieval = executor.retrieve(strategy, new RagQuery(query, subject, kbs, recorder));
        } catch (RuntimeException e) {
            String code = e instanceof RagPipelineException p ? p.code().name() : RagErrorCode.INTERNAL_ERROR.name();
            metrics.record(service, "ERROR", code, System.nanoTime() - start, recorder.steps());
            if (traced) {
                traceWriter.submit(() -> trace(traceContext, request, subject, "retrieve", strategy.configId(),
                        strategy.embeddingProfileId(), startedAt, start, query, kbs, recorder, "ERROR", code, null, List.of()));
            }
            throw e;
        }
        long elapsed = System.nanoTime() - start;
        String status = retrieval.evidence().isEmpty() ? "NO_EVIDENCE" : "RETRIEVED";
        metrics.record(service, status, null, elapsed, recorder.steps());
        List<String> ids = retrieval.evidence().stream().map(i -> i.chunk().getId()).filter(java.util.Objects::nonNull).toList();
        if (traced) {
            traceWriter.submit(() -> trace(traceContext, request, subject, "retrieve", strategy.configId(),
                    strategy.embeddingProfileId(), startedAt, start, query, kbs, recorder, status, null, null, ids));
        }
        List<RagEvidence> evidence = retrieval.evidence().stream().map(item -> {
            ChunkResult chunk = item.chunk();
            return new RagEvidence(item.position(), item.kind().name(), item.rank(), chunk.getId(), chunk.getDocumentId(),
                    chunk.getFilename(), chunk.getFileType(), chunk.getChunkIndex(), chunk.getKnowledgeBaseId(),
                    item.kind() == ContextBuilder.Kind.MATCH && chunk.getDistance() != null ? chunk.getSimilarity() : null,
                    chunk.getSourceStart(), chunk.getSourceEnd(), spanStatus(chunk).name(), chunk.getContent());
        }).toList();
        return ResponseEntity.ok(new RagRetrieveResponse(query, status, strategy.name(), strategy.configId(),
                retrieval.strategyId(), retrieval.retrievalPath() == null ? null : retrieval.retrievalPath().name(),
                retrieval.fallbackReason(), elapsed / 1_000_000, CorrelationIdFilter.of(request),
                traced ? traceContext.traceId() : null, evidence));
    }

    /** An answer stream ends after this long even if the provider is still producing (the gateway bounds it first). */
    static final long STREAM_TIMEOUT_MS = 180_000;
    /** Streams run on virtual threads; the provider gateway bounds the concurrent provider calls. */
    private final java.util.concurrent.ExecutorService streams = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor();

    @jakarta.annotation.PreDestroy
    void stopStreams() {
        streams.shutdownNow();
    }

    /**
     * Streaming answers (FR-CHAT-005, ADR-0004 §5): POST {query, enhanced?, knowledgeBaseIds?, strategy?} as for
     * POST /ask, answered as {@code text/event-stream} with the events {@code meta} (strategy, version, trace id),
     * {@code token} (text deltas, in order), {@code citations} (the sources), then {@code done} (status, timings),
     * or {@code error} (a problem detail) instead of {@code citations} and {@code done}. A request that fails
     * validation is a plain 400 problem before the stream starts. The time to the first token is exported as
     * {@code rag.query.ttft}. The path is under /ask, so the call is charged to the question budget.
     */
    @PostMapping(value = "/ask/stream", produces = org.springframework.http.MediaType.TEXT_EVENT_STREAM_VALUE)
    public org.springframework.web.servlet.mvc.method.annotation.SseEmitter askStream(@RequestBody Map<String, Object> body,
                                                                                     HttpServletRequest request) {
        boolean enhanced = Boolean.parseBoolean(String.valueOf(body.getOrDefault("enhanced", "false")));
        Object rawQuery = body.get("query");
        if (rawQuery != null && !(rawQuery instanceof String)) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "The query must be a string.");
        }
        Object rawStrategy = body.get("strategy");
        if (rawStrategy != null && !(rawStrategy instanceof String)) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "The strategy must be a string.");
        }
        if (rawStrategy != null && enhanced) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "Use either strategy or enhanced, not both.");
        }
        String query = (String) rawQuery;
        List<String> kbs = knowledgeBaseIds(body.get("knowledgeBaseIds"));
        validate(query);
        StrategyRegistry.Entry strategy = executor.resolve(rawStrategy != null ? (String) rawStrategy
                : enhanced ? BaselineStrategies.ADJACENT : BaselineStrategies.DENSE);
        StreamContext context = new StreamContext(query, kbs, strategy, Subjects.of(request), TraceContextFilter.of(request),
                CorrelationIdFilter.of(request), traceWriter.sampled(), Instant.now(), System.nanoTime(), request);
        var emitter = new org.springframework.web.servlet.mvc.method.annotation.SseEmitter(STREAM_TIMEOUT_MS);
        Map<String, String> mdc = org.slf4j.MDC.getCopyOfContextMap();
        streams.execute(() -> {
            if (mdc != null) {
                org.slf4j.MDC.setContextMap(mdc);
            }
            try {
                stream(context, emitter);
            } finally {
                org.slf4j.MDC.clear();
            }
        });
        return emitter;
    }

    private record StreamContext(String query, List<String> kbs, StrategyRegistry.Entry strategy, String subject,
                                 TraceParent traceContext, String correlationId, boolean traced, Instant startedAt,
                                 long start, HttpServletRequest request) {
    }

    /** Sends one event; a client that has gone away is not an error of the answer. */
    private static boolean send(org.springframework.web.servlet.mvc.method.annotation.SseEmitter emitter,
                                java.util.concurrent.atomic.AtomicBoolean open, String event, Object data) {
        if (!open.get()) {
            return false;
        }
        try {
            emitter.send(org.springframework.web.servlet.mvc.method.annotation.SseEmitter.event().name(event)
                    .data(data, org.springframework.http.MediaType.APPLICATION_JSON));
            return true;
        } catch (java.io.IOException | IllegalStateException e) {
            open.set(false);
            return false;
        }
    }

    private void stream(StreamContext c, org.springframework.web.servlet.mvc.method.annotation.SseEmitter emitter) {
        java.util.concurrent.atomic.AtomicBoolean open = new java.util.concurrent.atomic.AtomicBoolean(true);
        String service = c.strategy().strategy().service();
        String traceId = c.traced() ? c.traceContext().traceId() : null;
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("strategy", c.strategy().name());
        meta.put("strategyConfigId", c.strategy().configId());
        meta.put("correlationId", c.correlationId());
        if (traceId != null) {
            meta.put("traceId", traceId);
        }
        send(emitter, open, "meta", meta);
        TraceRecorder recorder = TraceRecorder.startingNow();
        java.util.concurrent.atomic.AtomicLong firstToken = new java.util.concurrent.atomic.AtomicLong(-1);
        java.util.function.Consumer<String> tokens = text -> {
            if (firstToken.compareAndSet(-1, System.nanoTime())) {
                metrics.recordTimeToFirstToken(service, firstToken.get() - c.start());
            }
            send(emitter, open, "token", Map.of("text", text));
        };
        RagAnswer answer;
        try {
            answer = executor.execute(c.strategy(), new RagQuery(c.query(), c.subject(), c.kbs(), recorder), tokens).answer();
        } catch (RuntimeException e) {
            RagErrorCode code = e instanceof RagPipelineException p ? p.code() : RagErrorCode.INTERNAL_ERROR;
            String detail = e instanceof RagPipelineException ? e.getMessage() : code.title();
            if (code == RagErrorCode.INTERNAL_ERROR) {
                log.error("Unexpected streaming failure (causes: {})", e.getClass().getSimpleName());
            } else {
                log.info("Streaming request failed: {}", code);
            }
            metrics.record(service, "ERROR", code.name(), System.nanoTime() - c.start(), recorder.steps());
            if (c.traced()) {
                traceWriter.submit(() -> trace(c.traceContext(), c.request(), c.subject(), "ask-stream", c.strategy().configId(),
                        c.strategy().embeddingProfileId(), c.startedAt(), c.start(), c.query(), c.kbs(), recorder, "ERROR",
                        code.name(), null, List.of()));
            }
            Map<String, Object> problem = new LinkedHashMap<>();
            problem.put("type", code.type());
            problem.put("title", code.title());
            problem.put("status", code.status().value());
            problem.put("detail", detail);
            problem.put("errorCode", code.name());
            problem.put("correlationId", c.correlationId());
            if (traceId != null) {
                problem.put("traceId", traceId);
            }
            send(emitter, open, "error", problem);
            emitter.complete();
            return;
        }
        if (firstToken.get() < 0) {
            tokens.accept(answer.response()); // the abstention, or a strategy that does not stream
        }
        long elapsed = System.nanoTime() - c.start();
        metrics.record(service, answer.status().name(), null, elapsed, recorder.steps());
        if (c.traced()) {
            List<String> ids = answer.evidence().stream().map(i -> i.chunk().getId()).filter(java.util.Objects::nonNull).toList();
            traceWriter.submit(() -> trace(c.traceContext(), c.request(), c.subject(), "ask-stream", c.strategy().configId(),
                    c.strategy().embeddingProfileId(), c.startedAt(), c.start(), c.query(), c.kbs(), recorder,
                    answer.status().name(), null, answer.response(), ids));
        }
        send(emitter, open, "citations", Map.of("sources", sources(answer.evidence())));
        Map<String, Object> done = new LinkedHashMap<>();
        done.put("status", answer.status().name());
        done.put("strategyId", answer.strategyId());
        done.put("processingTimeMs", elapsed / 1_000_000);
        done.put("timeToFirstTokenMs", (firstToken.get() - c.start()) / 1_000_000);
        send(emitter, open, "done", done);
        emitter.complete();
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
        health.put("enhancedAvailable", executor != null);
        return ResponseEntity.ok(health);
    }

    private ResponseEntity<RagResponse> ask(String query, List<String> kbs, Map<String, Boolean> features,
                                            String strategyName, HttpServletRequest request) {
        validate(query);
        if (kbs != null && kbs.size() > MAX_REQUESTED_KNOWLEDGE_BASES) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST,
                    "At most " + MAX_REQUESTED_KNOWLEDGE_BASES + " knowledge bases may be requested.");
        }
        StrategyRegistry.Entry strategy = executor.resolve(strategyName);
        String service = strategy.strategy().service();
        String configId = strategy.configId();
        Instant startedAt = Instant.now();
        TraceParent traceContext = TraceContextFilter.of(request);
        boolean traced = traceWriter.sampled();
        // Stages are always recorded (they feed the stage-latency metric); only sampled requests store a trace.
        TraceRecorder recorder = TraceRecorder.startingNow();
        String subject = Subjects.of(request);
        long start = System.nanoTime();
        RagAnswer answer;
        try {
            answer = executor.execute(strategy, new RagQuery(query, subject, kbs, recorder)).answer();
        } catch (RagPipelineException e) {
            metrics.record(service, "ERROR", e.code().name(), System.nanoTime() - start, recorder.steps());
            if (traced) {
                traceWriter.submit(() -> trace(traceContext, request, subject, "ask-" + service, configId,
                        strategy.embeddingProfileId(), startedAt, start, query, kbs, recorder,
                        "ERROR", e.code().name(), null, List.of()));
            }
            throw e;
        } catch (RuntimeException e) {
            // Mapped to INTERNAL_ERROR by RagExceptionHandler; counted the same way.
            metrics.record(service, "ERROR", RagErrorCode.INTERNAL_ERROR.name(), System.nanoTime() - start, recorder.steps());
            if (traced) {
                traceWriter.submit(() -> trace(traceContext, request, subject, "ask-" + service, configId,
                        strategy.embeddingProfileId(), startedAt, start, query, kbs, recorder,
                        "ERROR", RagErrorCode.INTERNAL_ERROR.name(), null, List.of()));
            }
            throw e;
        }
        long elapsed = System.nanoTime() - start;
        long millis = elapsed / 1_000_000;
        metrics.record(service, answer.status().name(), null, elapsed, recorder.steps());
        log.info("Query answered by {} in {} ms: status={}, {} source(s)", answer.strategyId(), millis, answer.status(),
                answer.evidence().size());
        if (traced) {
            traceWriter.submit(() -> trace(traceContext, request, subject, "ask-" + service, configId,
                        strategy.embeddingProfileId(), startedAt, start, query, kbs, recorder,
                    answer.status().name(), null, answer.response(),
                    answer.evidence().stream().map(i -> i.chunk().getId()).filter(java.util.Objects::nonNull).toList()));
        }
        return ResponseEntity.ok(new RagResponse(query, answer.response(), millis, service, features, answer.status(),
                answer.strategyId(), CorrelationIdFilter.of(request), sources(answer.evidence()),
                traced ? traceContext.traceId() : null, strategy.name(), configId));
    }

    private static ExecutionTrace trace(TraceParent context, HttpServletRequest request, String subject, String endpoint,
                                        String strategyConfigId, String embeddingProfileId, Instant startedAt,
                                        long startNanos, String query, List<String> kbs,
                                        TraceRecorder recorder, String status, String errorCode,
                                        String answer, List<String> sourceChunkIds) {
        int duration = (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - startNanos) / 1_000_000);
        return new ExecutionTrace(context.traceId(), CorrelationIdFilter.of(request), subject,
                endpoint.length() > 40 ? endpoint.substring(0, 40) : endpoint,
                strategyConfigId, embeddingProfileId, null, null, status, errorCode, startedAt, duration, null, null, null, null,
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
        return items.stream().map(item -> {
            ChunkResult chunk = item.chunk();
            return new RagSource(item.position(), item.kind().name(), item.rank(), chunk.getDocumentId(),
                    chunk.getFilename(), chunk.getFileType(), chunk.getChunkIndex(),
                    item.kind() == ContextBuilder.Kind.MATCH && chunk.getDistance() != null ? chunk.getSimilarity() : null,
                    chunk.getId(), chunk.getSourceStart(), chunk.getSourceEnd(), spanStatus(chunk).name());
        }).toList();
    }

    /** The span status of a stored chunk (AC-M3.1-04): offsets present and consistent with its text. */
    public static SourceSpan.Status spanStatus(ChunkResult chunk) {
        try {
            return new SourceSpan(chunk.getSourceStart(), chunk.getSourceEnd()).statusFor(chunk.getContent());
        } catch (IllegalArgumentException e) {
            return SourceSpan.Status.INCONSISTENT; // half or reversed offsets (the V4 CHECK prevents them)
        }
    }
}
