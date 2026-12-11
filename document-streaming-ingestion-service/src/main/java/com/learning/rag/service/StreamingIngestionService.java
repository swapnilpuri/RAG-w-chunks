package com.learning.rag.service;

import com.learning.rag.ingestion.IngestionFailedException;
import com.learning.rag.ingestion.IngestionPipeline;
import com.learning.rag.ingestion.IngestionResult;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Entry point of document ingestion used by the Camel route (Batch 2B). It is a thin, non-transactional
 * facade over {@link IngestionPipeline}: the former single {@code @Transactional} method that called the
 * embedding provider inside a database transaction and invoked its own {@code REQUIRES_NEW} methods
 * (where Spring's proxy never applied) has been removed (DEF-005..DEF-008).
 *
 * <p>Identity (HD-05): a file whose canonical content was already ingested is skipped, whatever its name,
 * and is not an error; a reused filename with changed content becomes a new document.
 */
@Service
@Slf4j
public class StreamingIngestionService {

    /** MDC key carrying the correlation id of the current ingestion (set by the route). */
    public static final String CORRELATION_ID = "correlationId";

    private final IngestionPipeline pipeline;
    private final MeterRegistry meterRegistry;

    /**
     * M1.4 (ARCH-004a): each ingestion is counted in {@code rag.ingestion.files} (tags {@code outcome}: succeeded,
     * skipped_duplicate, failed; {@code failure_class}: the reason code or none) and timed in
     * {@code rag.ingestion.duration}. Without a registry (plain unit wiring) nothing is recorded.
     */
    public StreamingIngestionService(IngestionPipeline pipeline, ObjectProvider<MeterRegistry> meterRegistry) {
        this.pipeline = pipeline;
        this.meterRegistry = meterRegistry.getIfAvailable();
    }

    /**
     * Ingests one file. Returns the outcome (ingested, or skipped as a duplicate); throws
     * {@link IngestionFailedException} with a deterministic failure class otherwise.
     */
    public IngestionResult ingestDocumentStreaming(File file, String filename, String fileType) {
        String correlationId = MDC.get(CORRELATION_ID);
        boolean own = correlationId == null || correlationId.isBlank();
        if (own) {
            correlationId = UUID.randomUUID().toString();
            MDC.put(CORRELATION_ID, correlationId);
        }
        try {
            log.info("Starting ingestion of {} ({})", filename, fileType);
            long start = System.nanoTime();
            String outcome = "failed";
            String failureClass = "INTERNAL_ERROR";
            try {
                IngestionResult result = pipeline.ingest(file, filename, fileType, correlationId);
                outcome = result.status().name().toLowerCase(Locale.ROOT);
                failureClass = "none";
                return result;
            } catch (IngestionFailedException e) {
                failureClass = e.failureClass().name();
                throw e;
            } finally {
                record(outcome, failureClass, System.nanoTime() - start);
            }
        } finally {
            if (own) {
                MDC.remove(CORRELATION_ID);
            }
        }
    }

    private void record(String outcome, String failureClass, long nanos) {
        if (meterRegistry == null) {
            return;
        }
        Counter.builder("rag.ingestion.files").description("Files processed by the ingestion pipeline")
                .tag("outcome", outcome).tag("failure_class", failureClass).register(meterRegistry).increment();
        Timer.builder("rag.ingestion.duration").description("End-to-end ingestion time of one file")
                .tag("outcome", outcome).publishPercentileHistogram().register(meterRegistry)
                .record(nanos, TimeUnit.NANOSECONDS);
    }
}
