package com.rag.learning.demorag.trace;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Set;

/**
 * Query meters (ADR-0006 §1, AC-M3.1-02, FR-OBS-010), exported through the Prometheus endpoint:
 * <ul>
 *   <li>{@code rag.query.requests}: questions answered or failed, by strategy;</li>
 *   <li>{@code rag.query.latency}: end-to-end time as a histogram, by strategy and status
 *       ({@code ANSWERED}, {@code NO_EVIDENCE} or {@code ERROR});</li>
 *   <li>{@code rag.query.errors}: failures by error code (the error class);</li>
 *   <li>{@code rag.query.stage.latency}: the pipeline stages (embed, scope, retrieve, context, generate);</li>
 *   <li>{@code rag.query.ttft}: time to the first streamed token (streaming only).</li>
 * </ul>
 * P50/P95/P99 are read from the histogram buckets ({@code histogram_quantile} in Prometheus), which, unlike
 * client-side percentiles, aggregate across instances. Tag values come from fixed sets only (never from request
 * content), so cardinality is bounded.
 */
@Component
public class QueryMetrics {

    static final Set<String> STAGES = Set.of("embed", "scope", "retrieve", "context", "generate");

    private final MeterRegistry meters;

    public QueryMetrics(MeterRegistry meters) {
        this.meters = meters;
    }

    /** Time to first token of a streamed answer (ADR-0006 §1, FR-CHAT-005), from the start of the request. */
    public void recordTimeToFirstToken(String strategy, long nanos) {
        Timer.builder("rag.query.ttft").description("Time to the first streamed token")
                .tag("strategy", strategy == null ? "unknown" : strategy)
                .publishPercentileHistogram()
                .register(meters).record(Duration.ofNanos(Math.max(0, nanos)));
    }

    /** Records one question; {@code errorCode} is null unless it failed. */
    public void record(String strategy, String status, String errorCode, long durationNanos,
                       List<TraceRecorder.Step> steps) {
        // The service value of a registered strategy: a fixed set, one per strategy bean.
        String strategyTag = strategy == null ? "unknown" : strategy;
        Counter.builder("rag.query.requests").description("Questions received by the query API")
                .tag("strategy", strategyTag).register(meters).increment();
        Timer.builder("rag.query.latency").description("End-to-end question latency")
                .tag("strategy", strategyTag).tag("status", status)
                .publishPercentileHistogram()
                .register(meters).record(Duration.ofNanos(Math.max(0, durationNanos)));
        if (errorCode != null) {
            Counter.builder("rag.query.errors").description("Failed questions by error code")
                    .tag("errorCode", errorCode).register(meters).increment();
        }
        for (TraceRecorder.Step step : steps) {
            if (STAGES.contains(step.name())) {
                Timer.builder("rag.query.stage.latency").description("Latency of one pipeline stage")
                        .tag("stage", step.name()).publishPercentileHistogram()
                        .register(meters).record(Duration.ofMillis(step.durationMs()));
            }
        }
    }
}
