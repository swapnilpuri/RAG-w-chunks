package com.learning.rag.ingestion;

/**
 * Outcome of a successful ingestion run: the document was ingested ({@link Status#SUCCEEDED}) or its
 * content was already present and nothing was done ({@link Status#SKIPPED_DUPLICATE}, zero provider calls).
 */
public record IngestionResult(String jobId, Status status, String documentId, int chunkCount, String contentHash) {

    public enum Status {
        SUCCEEDED,
        SKIPPED_DUPLICATE
    }
}
