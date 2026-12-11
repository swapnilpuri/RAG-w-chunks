package com.learning.rag.service;

import com.learning.rag.ingestion.IngestionFailedException;
import com.learning.rag.ingestion.IngestionPipeline;
import com.learning.rag.ingestion.IngestionResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.UUID;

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
@RequiredArgsConstructor
@Slf4j
public class StreamingIngestionService {

    /** MDC key carrying the correlation id of the current ingestion (set by the route). */
    public static final String CORRELATION_ID = "correlationId";

    private final IngestionPipeline pipeline;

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
            return pipeline.ingest(file, filename, fileType, correlationId);
        } finally {
            if (own) {
                MDC.remove(CORRELATION_ID);
            }
        }
    }
}
