package com.rag.learning.demorag.trace;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Writes execution traces after the response is computed (ADR-0006 §3): on one background thread with a
 * bounded queue, outside the retrieval snapshot, as the query role with INSERT only. When the queue is full
 * the trace is dropped and counted ({@code rag.trace.dropped}); a failed write is logged without content and
 * counted ({@code rag.trace.failed}). A request is never blocked or failed by tracing.
 */
@Component
@Slf4j
public class TraceWriter implements DisposableBean {

    static final String TRACE_SQL = "INSERT INTO rag_trace (trace_id, correlation_id, subject, endpoint, "
            + "strategy_config_id, embedding_profile_id, model_config_id, prompt_version_id, status, error_code, "
            + "capture, started_at, duration_ms, input_tokens, output_tokens, cost, price_version, request, response) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb)) "
            + "ON CONFLICT (trace_id) DO NOTHING";
    static final String STEP_SQL = "INSERT INTO rag_trace_step (trace_id, step_index, name, started_offset_ms, "
            + "duration_ms, detail) VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb))";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final TraceProperties properties;
    private final ObjectMapper json = new ObjectMapper();
    private final ThreadPoolExecutor executor;
    private final Counter written;
    private final Counter dropped;
    private final Counter failed;

    public TraceWriter(JdbcTemplate jdbc, PlatformTransactionManager transactionManager, TraceProperties properties,
                       MeterRegistry meters) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
        this.properties = properties;
        this.executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(properties.getQueueCapacity()), r -> {
                    Thread t = new Thread(r, "rag-trace-writer");
                    t.setDaemon(true);
                    return t;
                }, new ThreadPoolExecutor.AbortPolicy());
        this.written = Counter.builder("rag.trace.written").register(meters);
        this.dropped = Counter.builder("rag.trace.dropped").register(meters);
        this.failed = Counter.builder("rag.trace.failed").register(meters);
    }

    /** Whether this request is traced (enabled and sampled). */
    public boolean sampled() {
        double rate = properties.getSampleRate();
        return properties.isEnabled() && (rate >= 1.0 || ThreadLocalRandom.current().nextDouble() < rate);
    }

    /** Queues the trace; returns false (and counts) when it was dropped. Never throws. */
    public boolean submit(ExecutionTrace trace) {
        if (!properties.isEnabled()) {
            return false;
        }
        try {
            executor.execute(() -> write(trace));
            return true;
        } catch (RejectedExecutionException e) {
            dropped.increment();
            return false;
        }
    }

    /**
     * Builds and queues a trace; a failure while building it is counted as failed and never reaches the
     * request (tracing must not change an answer).
     */
    public boolean submit(java.util.function.Supplier<ExecutionTrace> trace) {
        if (!properties.isEnabled()) {
            return false;
        }
        ExecutionTrace built;
        try {
            built = trace.get();
        } catch (RuntimeException e) {
            failed.increment();
            log.warn("Could not build an execution trace ({})", e.getClass().getSimpleName());
            return false;
        }
        return submit(built);
    }

    void write(ExecutionTrace trace) {
        TraceCapture capture = properties.getCapture();
        try {
            String request = json.writeValueAsString(TraceRedactor.request(trace, capture));
            String response = json.writeValueAsString(TraceRedactor.response(trace, capture));
            List<TraceRecorder.Step> steps = trace.steps();
            String[] details = new String[steps.size()];
            for (int i = 0; i < details.length; i++) {
                details[i] = json.writeValueAsString(TraceRedactor.stepDetail(steps.get(i), capture));
            }
            tx.executeWithoutResult(status -> {
                int inserted = jdbc.update(TRACE_SQL, trace.traceId(), trace.correlationId(), trace.subject(),
                        trace.endpoint(), trace.strategyConfigId(), trace.embeddingProfileId(), trace.modelConfigId(),
                        trace.promptVersionId(), trace.status(), trace.errorCode(), capture.name(),
                        Timestamp.from(trace.startedAt()), trace.durationMs(), trace.inputTokens(), trace.outputTokens(),
                        trace.cost(), trace.priceVersion(), request, response);
                if (inserted == 0) {
                    return; // the same trace id twice (a retried client trace): the first one is kept
                }
                for (int i = 0; i < steps.size(); i++) {
                    TraceRecorder.Step step = steps.get(i);
                    jdbc.update(STEP_SQL, trace.traceId(), i, step.name(), step.startedOffsetMs(), step.durationMs(),
                            details[i]);
                }
            });
            written.increment();
        } catch (JsonProcessingException | RuntimeException e) {
            failed.increment();
            log.warn("Execution trace {} not written ({})", trace.traceId(), e.getClass().getSimpleName());
        }
    }

    /** Waits up to {@code millis} for queued traces (tests and shutdown). */
    public void flush(long millis) throws InterruptedException {
        long deadline = System.currentTimeMillis() + millis;
        while ((executor.getQueue().size() > 0 || executor.getActiveCount() > 0) && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
    }

    @Override
    public void destroy() throws InterruptedException {
        executor.shutdown();
        executor.awaitTermination(5, TimeUnit.SECONDS);
    }
}
