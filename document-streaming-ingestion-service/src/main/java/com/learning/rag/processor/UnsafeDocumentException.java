package com.learning.rag.processor;

import java.io.IOException;

/**
 * A file was refused by an ingestion safety limit before (or while) it was parsed (M1.4, SEC-005,
 * AC-FR-KB-021). The {@link Reason} is the deterministic reason code; the message names the limit and the
 * observed value, never document content.
 */
public class UnsafeDocumentException extends IOException {

    /** Why the file was refused. Each maps one-to-one onto an ingestion failure class. */
    public enum Reason {
        /** The file is larger than {@code rag.ingestion.safety.max-file-size}. */
        FILE_TOO_LARGE,
        /**
         * The archive inflates beyond {@code max-expanded-size}, beyond {@code max-compression-ratio} times its
         * size on disk, or has more than {@code max-archive-entries} entries (zip bomb).
         */
        DECOMPRESSION_LIMIT_EXCEEDED,
        /** The content is positively identified as a different format than its extension says. */
        CONTENT_TYPE_MISMATCH,
        /** A structural limit of the parsed document was exceeded (for example {@code max-pdf-pages}). */
        DOCUMENT_LIMIT_EXCEEDED
    }

    private final Reason reason;

    public UnsafeDocumentException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
