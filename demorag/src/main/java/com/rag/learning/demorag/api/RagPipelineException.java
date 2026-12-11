package com.rag.learning.demorag.api;

/**
 * A classified RAG failure. {@link #getMessage()} is a fixed, client-safe detail; the cause (which may
 * contain provider or database messages) is for logs only.
 */
public class RagPipelineException extends RuntimeException {

    private final RagErrorCode code;

    public RagPipelineException(RagErrorCode code, String safeDetail, Throwable cause) {
        super(safeDetail, cause);
        this.code = code;
    }

    public RagPipelineException(RagErrorCode code, String safeDetail) {
        this(code, safeDetail, null);
    }

    public RagErrorCode code() {
        return code;
    }
}
