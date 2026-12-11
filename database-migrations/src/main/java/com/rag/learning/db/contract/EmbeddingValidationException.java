package com.rag.learning.db.contract;

/**
 * A classified rejection of an embedding vector (M1.1-C, DEF-004, AC-M1.1-05). Never retried, never
 * repaired: vectors are not truncated, padded, rescaled or re-embedded.
 */
public class EmbeddingValidationException extends RuntimeException {

    /** Stable classification codes. */
    public enum Code {
        /** No vector was supplied. */
        EMBEDDING_MISSING,
        /** The vector length differs from {@link SchemaContract#EMBEDDING_DIMENSIONS}. */
        EMBEDDING_DIMENSION_MISMATCH,
        /** The vector contains NaN or an infinite value. */
        EMBEDDING_NON_FINITE_VALUE,
        /** The vector has zero norm, so its cosine distance is undefined. */
        EMBEDDING_ZERO_NORM,
        /** A value lies outside the half-precision range, so the halfvec ANN index cannot hold it. */
        EMBEDDING_HALFVEC_OVERFLOW,
        /** Every value underflows to zero in half precision, so the halfvec ANN form has zero norm. */
        EMBEDDING_HALFVEC_ZERO_NORM,
        /**
         * The L2 norm differs from 1 by more than {@link EmbeddingVectors#UNIT_NORM_TOLERANCE} (Batch 2B,
         * DEF-017, AC-M1.3-07). Checked where provider vectors enter the system (ingestion before
         * persistence, the query path before retrieval).
         */
        EMBEDDING_NOT_UNIT_NORM
    }

    private final Code code;

    public EmbeddingValidationException(Code code, String message) {
        super(code + ": " + message);
        this.code = code;
    }

    public Code code() {
        return code;
    }
}
