package com.learning.rag.ingestion;

import com.learning.rag.processor.StreamingDocumentProcessor;
import com.learning.rag.processor.UnsafeDocumentException;
import com.learning.rag.service.CanonicalText;
import com.learning.rag.service.StreamingChunkingService;
import com.rag.learning.db.contract.EmbeddingValidationException;
import com.rag.learning.db.contract.EmbeddingVectors;
import com.rag.learning.db.contract.SchemaContract;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The ingestion pipeline (Batch 2B: DEF-005..DEF-012, HD-05). One run ingests one file:
 *
 * <ol>
 *   <li>a job record is started (RUNNING);</li>
 *   <li>pass 1 streams the canonical extracted text ({@link CanonicalText}) into SHA-256; no usable text is
 *       {@link IngestionFailureClass#NO_EXTRACTABLE_TEXT}, never a READY document with zero chunks;</li>
 *   <li>identical content already READY is skipped ({@code SKIPPED_DUPLICATE}) with zero provider calls,
 *       whatever the filename; changed content under a reused filename becomes a separate document;</li>
 *   <li>a PENDING document is staged (the unique content-hash index decides concurrent races);</li>
 *   <li>pass 2 streams the canonical text again through the chunker and, at the same time, through a
 *       second SHA-256 ({@link CanonicalText#digesting}); chunks are embedded in batches <em>outside</em> any
 *       database transaction, every vector is validated (dimension, finiteness, unit norm) and each batch is
 *       written in one short transaction;</li>
 *   <li>the second digest (hash and length of the whole pass-2 text) must equal the pass-1 digest, so the
 *       persisted chunks are exactly the content the identity hash describes; a mismatch is
 *       {@link IngestionFailureClass#CONTENT_CHANGED} and nothing is published (REV-B2B-02, bounded memory:
 *       no copy of the text is kept);</li>
 *   <li>the document is published PENDING to READY <em>and</em> the job completed SUCCEEDED in one short
 *       transaction with row-count validation (REV-B2B-01), so a READY document always has a SUCCEEDED
 *       owning job. If the outcome of that commit is unknown (for example the connection broke during
 *       commit), the job row decides: SUCCEEDED means it committed.</li>
 * </ol>
 *
 * <p>On any failure the staged document and its chunks are removed and the job is marked FAILED with a
 * deterministic {@link IngestionFailureClass}; retrying the same file is idempotent. Readers never see a
 * PENDING document (retrieval reads READY documents only). The class is not transactional and calls the
 * store through its interface, so there is no self-invocation.
 */
@Component
@Slf4j
public class IngestionPipeline {

    /** File types the processor can extract. */
    public static final Set<String> SUPPORTED_TYPES = Set.of("txt", "md", "markdown", "pdf", "docx", "xlsx");

    private final IngestionStore store;
    private final StreamingDocumentProcessor processor;
    private final StreamingChunkingService chunker;
    private final TextEmbedder embedder;
    private final ObjectMapper objectMapper;
    private final int batchSize;

    public IngestionPipeline(IngestionStore store, StreamingDocumentProcessor processor, StreamingChunkingService chunker,
                             TextEmbedder embedder, ObjectMapper objectMapper,
                             @Value("${embedding.batch-size:10}") int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("embedding.batch-size must be at least 1, was " + batchSize);
        }
        this.store = store;
        this.processor = processor;
        this.chunker = chunker;
        this.embedder = embedder;
        this.objectMapper = objectMapper;
        this.batchSize = batchSize;
    }

    /** A failure of a known stage, carrying its class; internal to the pipeline. */
    static final class StageFailure extends RuntimeException {
        final IngestionFailureClass failureClass;

        StageFailure(IngestionFailureClass failureClass, String message, Throwable cause) {
            super(message, cause);
            this.failureClass = failureClass;
        }
    }

    public IngestionResult ingest(File file, String filename, String fileType, String correlationId) {
        String type = fileType == null ? "" : fileType.toLowerCase();
        String jobId;
        try {
            // Fail closed before any write or provider call when this instance does not own ingestion.
            store.requireOwnership();
            jobId = store.startJob(correlationId, filename, type.length() > 10 ? type.substring(0, 10) : type);
        } catch (RuntimeException e) {
            IngestionFailureClass failureClass = classify(e) == IngestionFailureClass.OWNERSHIP_LOST
                    ? IngestionFailureClass.OWNERSHIP_LOST : IngestionFailureClass.DATABASE_FAILURE;
            throw new IngestionFailedException(null, failureClass, "the ingestion job could not be recorded", e);
        }
        String documentId = null;
        String hash = null;
        int chunks = 0;
        boolean publishing = false;
        try {
            if (!SUPPORTED_TYPES.contains(type)) {
                throw new StageFailure(IngestionFailureClass.UNSUPPORTED_FILE_TYPE, "unsupported file type '" + type + "'", null);
            }
            CanonicalText.Digest digest = digest(file, type);
            if (digest.empty()) {
                throw new StageFailure(IngestionFailureClass.NO_EXTRACTABLE_TEXT,
                        "the file has no extractable text (empty, whitespace-only or image-only)", null);
            }
            hash = digest.sha256();
            int attempt = store.recordHash(jobId, hash);
            Optional<IngestionStore.ExistingDocument> existing = store.findByHash(hash);
            if (existing.isEmpty()) {
                documentId = store.createPendingDocument(filename, type, hash, metadata(file, filename, digest.length(), null))
                        .orElse(null);
                if (documentId == null) {
                    existing = store.findByHash(hash);
                }
            }
            if (documentId == null) {
                IngestionStore.ExistingDocument other = existing.orElseThrow(() -> new StageFailure(
                        IngestionFailureClass.DUPLICATE_IN_PROGRESS, "identical content was staged and removed concurrently", null));
                if (!SchemaContract.DOCUMENT_STATUS_READY.equals(other.status())) {
                    throw new StageFailure(IngestionFailureClass.DUPLICATE_IN_PROGRESS,
                            "identical content is being ingested by another job (document " + other.id() + ")", null);
                }
                store.completeAsDuplicate(jobId, other.id());
                log.info("Skipped {}: identical content is already ingested as document {} (job {}, 0 provider calls)",
                        filename, other.id(), jobId);
                return new IngestionResult(jobId, IngestionResult.Status.SKIPPED_DUPLICATE, other.id(), 0, hash);
            }

            Pass2 pass2 = chunkEmbedAndWrite(file, type, documentId);
            if (!pass2.digest().equals(digest)) {
                throw new StageFailure(IngestionFailureClass.CONTENT_CHANGED, "the extracted content changed between the "
                        + "hashing pass and the chunking pass (pass 1: " + digest.length() + " chars, " + abbreviate(digest.sha256())
                        + "; pass 2: " + pass2.digest().length() + " chars, " + abbreviate(pass2.digest().sha256())
                        + "); nothing was published", null);
            }
            chunks = pass2.chunks();
            if (chunks == 0) {
                throw new StageFailure(IngestionFailureClass.NO_EXTRACTABLE_TEXT, "the canonical text produced no chunks", null);
            }
            publishing = true;
            store.publishAndComplete(jobId, documentId, chunks, metadata(file, filename, digest.length(), chunks));
            log.info("Ingested {} as document {}: {} chunks (job {}, attempt {})", filename, documentId, chunks, jobId, attempt);
            return new IngestionResult(jobId, IngestionResult.Status.SUCCEEDED, documentId, chunks, hash);
        } catch (Throwable failure) {
            if (publishing && committed(jobId, failure)) {
                // The publication committed although its call failed (ambiguous commit): it is a success.
                log.warn("Publication of document {} committed despite a reported failure ({}); job {} is SUCCEEDED",
                        documentId, failure.getClass().getSimpleName(), jobId);
                return new IngestionResult(jobId, IngestionResult.Status.SUCCEEDED, documentId, chunks, hash);
            }
            IngestionFailureClass failureClass = classify(failure);
            String message = failure instanceof StageFailure ? failure.getMessage() : describe(failureClass, failure);
            if (documentId != null) {
                try {
                    store.discardPending(documentId);
                } catch (RuntimeException cleanup) {
                    // Startup recovery removes PENDING documents that could not be discarded here.
                    failure.addSuppressed(cleanup);
                }
            }
            try {
                store.failJob(jobId, failureClass, message, null);
            } catch (RuntimeException record) {
                failure.addSuppressed(record);
            }
            if (failure instanceof InterruptedException || failure.getCause() instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.warn("Ingestion of {} failed (job {}): {} {}", filename, jobId, failureClass, message);
            throw new IngestionFailedException(jobId, failureClass, message, failure);
        }
    }

    private CanonicalText.Digest digest(File file, String type) {
        try {
            // digest(...) closes the reader and every parser resource it owns.
            return CanonicalText.digest(processor.getDocumentReader(file, type));
        } catch (IOException | RuntimeException e) {
            throw extractionFailure(e);
        }
    }

    /**
     * Classifies a failure to open or read the file (M1.4, SEC-005): a refusal by an ingestion safety limit
     * keeps its reason code, POI's own zip-bomb guard counts as a decompression limit, anything else is
     * EXTRACTION_FAILED as before.
     */
    static StageFailure extractionFailure(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof UnsafeDocumentException unsafe) {
                return new StageFailure(switch (unsafe.reason()) {
                    case FILE_TOO_LARGE -> IngestionFailureClass.FILE_TOO_LARGE;
                    case DECOMPRESSION_LIMIT_EXCEEDED -> IngestionFailureClass.DECOMPRESSION_LIMIT_EXCEEDED;
                    case CONTENT_TYPE_MISMATCH -> IngestionFailureClass.CONTENT_TYPE_MISMATCH;
                    case DOCUMENT_LIMIT_EXCEEDED -> IngestionFailureClass.DOCUMENT_LIMIT_EXCEEDED;
                }, unsafe.getMessage(), e);
            }
            if (t.getMessage() != null && t.getMessage().contains("Zip bomb detected")) {
                return new StageFailure(IngestionFailureClass.DECOMPRESSION_LIMIT_EXCEEDED,
                        "the archive was refused by the parser's zip-bomb guard", e);
            }
        }
        return new StageFailure(IngestionFailureClass.EXTRACTION_FAILED, "the file could not be read", e);
    }

    /** Outcome of pass 2: the number of chunks written and the digest of exactly the text that was chunked. */
    record Pass2(int chunks, CanonicalText.Digest digest) {
    }

    /**
     * True when the job row says the publication committed although the call reported a failure (REV-B2B-01).
     * A failure to read the job row leaves the outcome unknown: the run is then reported failed, and the
     * cleanup below only removes a document that is still PENDING, so a committed READY document is never
     * removed; its job row stays SUCCEEDED.
     */
    private boolean committed(String jobId, Throwable failure) {
        try {
            return store.jobStatus(jobId).filter(IngestionResult.Status.SUCCEEDED.name()::equals).isPresent();
        } catch (RuntimeException e) {
            failure.addSuppressed(e);
            return false;
        }
    }

    private static String abbreviate(String sha256) {
        return sha256.substring(0, 12) + "...";
    }

    private Pass2 chunkEmbedAndWrite(File file, String type, String documentId) {
        List<StreamingChunkingService.Chunk> pending = new ArrayList<>(batchSize);
        CanonicalText.DigestingReader reader;
        try {
            reader = CanonicalText.digesting(processor.getDocumentReader(file, type));
        } catch (IOException | RuntimeException e) {
            throw extractionFailure(e);
        }
        int count;
        CanonicalText.Digest pass2Digest;
        try {
            count = chunker.stream(reader, chunk -> {
                pending.add(chunk);
                if (pending.size() == batchSize) {
                    embedAndWrite(documentId, pending);
                    pending.clear();
                }
            });
            // The chunker reads to the end; the digest refuses a text whose end was not reached.
            pass2Digest = reader.endReached() ? reader.digest() : new CanonicalText.Digest("incomplete", -1);
        } catch (StreamingChunkingService.ChunkConsumerException e) {
            throw e.getCause() instanceof RuntimeException r ? r : new StageFailure(IngestionFailureClass.INTERNAL_ERROR,
                    "chunk processing failed", e.getCause());
        } catch (IOException e) {
            throw new StageFailure(IngestionFailureClass.EXTRACTION_FAILED, "the file could not be read", e);
        }
        if (!pending.isEmpty()) {
            embedAndWrite(documentId, pending);
        }
        return new Pass2(count, pass2Digest);
    }

    /** Embeds a batch outside any transaction, validates every vector, then writes the batch in one transaction. */
    private void embedAndWrite(String documentId, List<StreamingChunkingService.Chunk> batch) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("embedding provider must not be called inside a database transaction");
        }
        // No provider call for an instance that no longer owns ingestion (its batch could not be written).
        store.requireOwnership();
        List<IngestionStore.ChunkRow> rows = new ArrayList<>(batch.size());
        for (StreamingChunkingService.Chunk chunk : batch) {
            float[] vector;
            try {
                vector = embedder.embed(chunk.text());
            } catch (ProviderDisabledException e) {
                throw new StageFailure(IngestionFailureClass.PROVIDER_DISABLED, e.getMessage(), e);
            } catch (InterruptedIOException e) {
                throw new StageFailure(IngestionFailureClass.EMBEDDING_FAILURE, "the embedding provider timed out", e);
            } catch (IOException | RuntimeException e) {
                if (e instanceof EmbeddingValidationException) {
                    throw new StageFailure(IngestionFailureClass.EMBEDDING_INVALID, e.getMessage(), e);
                }
                throw new StageFailure(IngestionFailureClass.EMBEDDING_FAILURE, "the embedding provider failed", e);
            }
            try {
                EmbeddingVectors.requireUnitNorm(vector);
            } catch (EmbeddingValidationException e) {
                // Classified rejection before persistence (DEF-004, DEF-012): nothing is truncated, padded,
                // rescaled or re-embedded, and the staged document is discarded.
                throw new StageFailure(IngestionFailureClass.EMBEDDING_INVALID, e.getMessage(), e);
            }
            int tokens = chunker.estimateTokenCount(chunk.text());
            // FR-CHK-014: the chunk is the exact [start, end) slice of the canonical text, so the span is stored
            // with it and citations resolve to the original characters.
            rows.add(new IngestionStore.ChunkRow(chunk.index(), chunk.text(), vector, tokens,
                    json(chunkMetadata(chunk.text().length(), tokens)), chunk.start(), chunk.end()));
        }
        store.insertChunks(documentId, rows);
    }

    private static Map<String, Object> chunkMetadata(int characters, int tokens) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("characterCount", characters);
        m.put("estimatedTokens", tokens);
        return m;
    }

    /**
     * Document metadata. {@code originalPath} is the logical source URI {@code input/<file name>}, relative to the
     * configured input folder (M1.4, SEC-007; M0 decision: new rows store relative paths). The host's absolute
     * path, which can reveal user names and folder structure, is never stored. Existing rows are unchanged.
     */
    private String metadata(File file, String filename, long contentLength, Integer totalChunks) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("fileSize", file.length());
        m.put("originalPath", "input/" + filename);
        m.put("contentLength", contentLength);
        if (totalChunks != null) {
            m.put("totalChunks", totalChunks);
        }
        return json(m);
    }

    private String json(Map<String, Object> map) {
        return objectMapper.writeValueAsString(map);
    }

    static IngestionFailureClass classify(Throwable failure) {
        if (failure instanceof StageFailure stage) {
            return stage.failureClass;
        }
        for (Throwable t = failure; t != null; t = t.getCause()) {
            if (t instanceof IngestionOwnershipException) {
                return IngestionFailureClass.OWNERSHIP_LOST;
            }
        }
        for (Throwable t = failure; t != null; t = t.getCause()) {
            if (t instanceof DataAccessException || t instanceof java.sql.SQLException) {
                return IngestionFailureClass.DATABASE_FAILURE;
            }
            if (t instanceof InterruptedException) {
                return IngestionFailureClass.INTERRUPTED;
            }
        }
        return IngestionFailureClass.INTERNAL_ERROR;
    }

    /** A bounded, sanitized description: the class and the exception type, never provider payloads or keys. */
    private static String describe(IngestionFailureClass failureClass, Throwable failure) {
        return switch (failureClass) {
            case DATABASE_FAILURE -> "a database operation failed";
            case INTERRUPTED -> "the ingestion was interrupted";
            default -> "unexpected failure";
        } + " (" + failure.getClass().getSimpleName() + ")";
    }
}
