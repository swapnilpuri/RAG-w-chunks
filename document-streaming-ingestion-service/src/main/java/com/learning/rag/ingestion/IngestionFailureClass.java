package com.learning.rag.ingestion;

/**
 * Deterministic classification of a failed ingestion (Batch 2B, DEF-012, AC-M1.2-06). Every failed input
 * file has an {@code ingestion_job} row with one of these classes and its retryability. A retryable failure
 * can be re-run by putting the same file into the input folder again: the run is idempotent (a staged
 * document of the failed attempt has been removed, and identical content that did complete is skipped as a
 * duplicate).
 */
public enum IngestionFailureClass {

    /** The document has no usable text after canonical extraction (empty, whitespace-only, image-only). */
    NO_EXTRACTABLE_TEXT(false),
    /** The file type is not supported. */
    UNSUPPORTED_FILE_TYPE(false),
    /** The parser could not open or read the file (corrupt or malformed). */
    EXTRACTION_FAILED(false),
    /** M1.4 (SEC-005): the file is larger than {@code rag.ingestion.safety.max-file-size}. */
    FILE_TOO_LARGE(false),
    /** M1.4 (SEC-005): a DOCX/XLSX package breaks the inflated-size, compression-ratio or entry limit (zip bomb). */
    DECOMPRESSION_LIMIT_EXCEEDED(false),
    /** M1.4 (SEC-005): the content is positively identified as another format than the file extension says. */
    CONTENT_TYPE_MISMATCH(false),
    /** M1.4 (SEC-005): a structural limit of the parsed document was exceeded, such as the PDF page limit. */
    DOCUMENT_LIMIT_EXCEEDED(false),
    /** The embedding provider failed or timed out (transient by nature). */
    EMBEDDING_FAILURE(true),
    /** M1.4 (FR-MDL-013): cloud embedding calls are not enabled; retry after enabling them. */
    PROVIDER_DISABLED(true),
    /** The provider returned a vector that violates the schema contract (dimension, finiteness, unit norm). */
    EMBEDDING_INVALID(false),
    /** The database was unreachable or a write failed. */
    DATABASE_FAILURE(true),
    /** Identical content is being ingested by another job right now. */
    DUPLICATE_IN_PROGRESS(true),
    /** The service stopped while the job was running (recorded by startup recovery). */
    INTERRUPTED(true),
    /**
     * The canonical text of the second (chunking) extraction pass differs from the text hashed by the first
     * pass (the file changed while it was ingested, or the extractor is not deterministic); nothing is
     * published (REV-B2B-02). Retrying re-reads and re-hashes the file.
     */
    CONTENT_CHANGED(true),
    /** This instance lost (or never had) ingestion ownership of the database (REV-B2B-03); nothing is published. */
    OWNERSHIP_LOST(true),
    /** Any other failure. */
    INTERNAL_ERROR(false);

    private final boolean retryable;

    IngestionFailureClass(boolean retryable) {
        this.retryable = retryable;
    }

    public boolean retryable() {
        return retryable;
    }
}
