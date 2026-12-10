package com.rag.learning.db.contract;

import com.rag.learning.db.contract.EmbeddingValidationException.Code;

/**
 * Validation and exact text encoding of embedding vectors against the schema contract (M1.1-C,
 * DEF-004). Used by ingestion before persistence and by retrieval before a query.
 *
 * <p>Rules: exactly {@link SchemaContract#EMBEDDING_DIMENSIONS} values; every value finite; non-zero
 * norm (cosine distance is undefined otherwise); every value representable in half precision
 * (|x| &lt;= 65504), because the ANN index stores {@code embedding::halfvec(3072)} and PostgreSQL rejects
 * a row whose halfvec conversion overflows; and a non-zero norm after half-precision rounding. Values
 * are never modified.
 */
public final class EmbeddingVectors {

    /** Largest finite IEEE 754 half-precision value. */
    public static final float HALF_MAX = 65504f;

    private EmbeddingVectors() {
    }

    /** Validates a vector for storage in, or a query against, {@code document_chunks.embedding}. */
    public static void validate(float[] vector) {
        validate(vector, SchemaContract.EMBEDDING_DIMENSIONS);
    }

    static void validate(float[] vector, int expectedDimensions) {
        if (vector == null) {
            throw new EmbeddingValidationException(Code.EMBEDDING_MISSING, "no embedding vector was supplied");
        }
        if (vector.length != expectedDimensions) {
            throw new EmbeddingValidationException(Code.EMBEDDING_DIMENSION_MISMATCH,
                    "expected " + expectedDimensions + " dimensions (schema vector(" + expectedDimensions
                            + ")), got " + vector.length + ". The embedding model or its output dimensionality "
                            + "does not match the stored schema; vectors are never truncated or padded.");
        }
        double norm = 0;
        double halfNorm = 0;
        for (int i = 0; i < vector.length; i++) {
            float v = vector[i];
            if (!Float.isFinite(v)) {
                throw new EmbeddingValidationException(Code.EMBEDDING_NON_FINITE_VALUE,
                        "value at index " + i + " is " + v);
            }
            if (Math.abs(v) > HALF_MAX) {
                throw new EmbeddingValidationException(Code.EMBEDDING_HALFVEC_OVERFLOW,
                        "value at index " + i + " (" + v + ") is outside the half-precision range +/-" + HALF_MAX
                                + " required by the halfvec ANN index");
            }
            norm += (double) v * v;
            float h = Float.float16ToFloat(Float.floatToFloat16(v));
            halfNorm += (double) h * h;
        }
        if (norm == 0) {
            throw new EmbeddingValidationException(Code.EMBEDDING_ZERO_NORM,
                    "the vector has zero norm, so its cosine distance is undefined");
        }
        if (halfNorm == 0) {
            throw new EmbeddingValidationException(Code.EMBEDDING_HALFVEC_ZERO_NORM,
                    "every value underflows to zero in half precision, so the ANN index form has zero norm");
        }
    }

    /**
     * pgvector text form ({@code [v1,v2,...]}) using the shortest decimal representation that
     * round-trips to the same float, independent of the default locale.
     */
    public static String toPgVectorText(float[] vector) {
        StringBuilder sb = new StringBuilder(vector.length * 12 + 2).append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(Float.toString(vector[i]));
        }
        return sb.append(']').toString();
    }
}
