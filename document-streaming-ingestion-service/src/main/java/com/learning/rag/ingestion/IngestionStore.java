package com.learning.rag.ingestion;

import java.util.List;
import java.util.Optional;

/**
 * Persistence port of the ingestion pipeline (Batch 2B, DEF-008). Every method is one short, bounded
 * database transaction of its own; no method calls a provider and the pipeline never calls a provider
 * inside one of them.
 */
public interface IngestionStore {

    /** A chunk ready to be written: text, validated vector and estimated tokens. */
    record ChunkRow(int index, String content, float[] embedding, int tokenCount, String metadataJson) {
    }

    /** An existing document with a given content hash. */
    record ExistingDocument(String id, String status) {
    }

    /** Inserts a RUNNING job (attempt 1) and returns its id. */
    String startJob(String correlationId, String filename, String fileType);

    /** Records the content hash on the job and sets its attempt number (1 + earlier failed jobs of that content). */
    int recordHash(String jobId, String contentHash);

    Optional<ExistingDocument> findByHash(String contentHash);

    /**
     * Inserts a PENDING document with the content hash; empty when another document holds the hash (the
     * unique index decided a concurrent race).
     */
    Optional<String> createPendingDocument(String filename, String fileType, String contentHash, String metadataJson);

    /** Inserts a batch of chunks of a PENDING document in one transaction. */
    void insertChunks(String documentId, List<ChunkRow> chunks);

    /** PENDING to READY with the final chunk count and metadata; fails if the document is not PENDING. */
    void publish(String documentId, int totalChunks, String metadataJson);

    /** Removes a PENDING document and its chunks (failed or interrupted ingestion). Returns whether it existed. */
    boolean discardPending(String documentId);

    void finishJob(String jobId, IngestionResult.Status status, String documentId, int chunkCount);

    void failJob(String jobId, IngestionFailureClass failureClass, String message, String documentId);

    /** Startup recovery: removes PENDING documents and marks RUNNING jobs INTERRUPTED. Returns {documents, jobs}. */
    int[] recoverInterrupted();
}
