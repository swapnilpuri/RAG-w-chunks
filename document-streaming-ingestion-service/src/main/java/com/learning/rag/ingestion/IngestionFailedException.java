package com.learning.rag.ingestion;

/**
 * A classified ingestion failure. The job record (when one could be written) carries the same class; the
 * cause is kept for logs only and never stored verbatim.
 */
public class IngestionFailedException extends RuntimeException {

    private final transient String jobId;
    private final IngestionFailureClass failureClass;

    public IngestionFailedException(String jobId, IngestionFailureClass failureClass, String message, Throwable cause) {
        super(failureClass + ": " + message, cause);
        this.jobId = jobId;
        this.failureClass = failureClass;
    }

    /** The job record id, or null when no job record could be written (for example the database is down). */
    public String jobId() {
        return jobId;
    }

    public IngestionFailureClass failureClass() {
        return failureClass;
    }

    public boolean retryable() {
        return failureClass.retryable();
    }
}
