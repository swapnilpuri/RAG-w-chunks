package com.learning.rag.ingestion;

/**
 * This instance does not (or no longer) own ingestion of its database (REV-B2B-03, ADR-0002): a second
 * instance refuses to start, and a write after ownership was lost is refused.
 */
public class IngestionOwnershipException extends RuntimeException {

    public IngestionOwnershipException(String message) {
        super(message);
    }

    public IngestionOwnershipException(String message, Throwable cause) {
        super(message, cause);
    }
}
