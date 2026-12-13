package com.rag.learning.demorag.trace;

import com.fasterxml.jackson.core.JsonProcessingException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;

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

    private final TraceStore store;
    private final TraceProperties properties;
    private final ThreadPoolExecutor executor;
    private final Counter written;
    private final Counter dropped;
    private final Counter failed;

    /** Writes to the database without registering configurations (unit tests). */
    public TraceWriter(JdbcTemplate jdbc, PlatformTransactionManager transactionManager, TraceProperties properties,
                       MeterRegistry meters) {
        this(new JdbcTraceStore(jdbc, transactionManager, null), properties, meters);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public TraceWriter(TraceStore store, TraceProperties properties, MeterRegistry meters) {
        this.store = store;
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
        try {
            store.store(trace, properties.getCapture());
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
