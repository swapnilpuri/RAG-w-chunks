package com.learning.rag.ingestion;

import java.util.List;
import java.util.Optional;

/**
 * Persistence port of the ingestion pipeline (Batch 2B, DEF-008). Every method is one short, bounded
 * database transaction of its own; no method calls a provider and the pipeline never calls a provider
 * inside one of them.
 *
 * <p>State transitions validate their affected row counts (REV-B2B-01): a transition that does not find
 * its row in the expected state throws {@link IllegalStateException} and rolls back, instead of silently
 * succeeding. Every write, progress and cleanup alike, can only commit while this instance owns ingestion
 * (REV-B2B-03, REV-B2B-03-R1); an instance that lost ownership writes nothing, and the interrupted work is
 * cleaned up by the next owner's startup recovery.
 */
public interface IngestionStore {

    /** A chunk ready to be written: text, validated vector and estimated tokens. */
    record ChunkRow(int index, String content, float[] embedding, int tokenCount, String metadataJson,
                    Long sourceStart, Long sourceEnd) {

        /** A row without a recorded source span (citations then report the span as unavailable). */
        public ChunkRow(int index, String content, float[] embedding, int tokenCount, String metadataJson) {
            this(index, content, embedding, tokenCount, metadataJson, null, null);
        }
    }

    /** An existing document with a given content hash. */
    record ExistingDocument(String id, String status) {
    }

    /**
     * Fails fast, without a write, when this instance does not own ingestion (checked before a run starts and
     * before every provider call, so an instance without ownership neither writes nor calls the provider).
     *
     * @throws IngestionOwnershipException when it does not
     */
    void requireOwnership();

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

    /**
     * Publishes the document and completes its job in <em>one</em> transaction (REV-B2B-01, AC-M1.2-06): the
     * document goes PENDING to READY with its final chunk count and metadata, and the job RUNNING to
     * SUCCEEDED. If either row is not in the expected state (exactly one row each), nothing changes and
     * {@link IllegalStateException} is thrown; so a READY document always has a SUCCEEDED owning job.
     */
    void publishAndComplete(String jobId, String documentId, int totalChunks, String metadataJson);

    /** Removes a PENDING document and its chunks (failed or interrupted ingestion). Returns whether it existed. */
    boolean discardPending(String documentId);

    /** RUNNING to SKIPPED_DUPLICATE, pointing at the existing READY document; exactly one row or it throws. */
    void completeAsDuplicate(String jobId, String documentId);

    /** RUNNING to FAILED with its class; exactly one row or it throws (the job was already terminal). */
    void failJob(String jobId, IngestionFailureClass failureClass, String message, String documentId);

    /** The job's current status, if the job exists (to resolve an ambiguous commit outcome). */
    Optional<String> jobStatus(String jobId);

    /** Startup recovery: removes PENDING documents and marks RUNNING jobs INTERRUPTED. Returns {documents, jobs}. */
    int[] recoverInterrupted();
}
