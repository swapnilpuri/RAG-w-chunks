package com.rag.learning.db.contract;

import com.rag.learning.db.contract.EmbeddingValidationException.Code;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** M1.1-C / DEF-004 / AC-M1.1-05: classified embedding validation; vectors are never modified. */
class EmbeddingVectorsTest {

    private static float[] valid() {
        float[] v = new float[SchemaContract.EMBEDDING_DIMENSIONS];
        for (int i = 0; i < v.length; i++) {
            v[i] = (float) Math.sin(i + 1) * 0.05f;
        }
        return v;
    }

    @Test
    void acceptsAValidVectorWithoutModifyingIt() {
        float[] v = valid();
        float[] copy = v.clone();
        EmbeddingVectors.validate(v);
        assertThat(v).containsExactly(copy);
    }

    @Test
    void rejectsMissingVector() {
        assertThatThrownBy(() -> EmbeddingVectors.validate(null))
                .isInstanceOfSatisfying(EmbeddingValidationException.class, e -> assertThat(e.code()).isEqualTo(Code.EMBEDDING_MISSING));
    }

    @Test
    void rejectsDimensionMismatchInBothDirectionsWithoutTruncatingOrPadding() {
        for (int dims : new int[]{0, 768, 1536, 3071, 3073}) {
            float[] v = new float[dims];
            Arrays.fill(v, 0.01f);
            assertThatThrownBy(() -> EmbeddingVectors.validate(v))
                    .isInstanceOfSatisfying(EmbeddingValidationException.class, e -> {
                        assertThat(e.code()).isEqualTo(Code.EMBEDDING_DIMENSION_MISMATCH);
                        assertThat(e.getMessage()).contains("expected 3072").contains("got " + dims);
                    });
            assertThat(v).hasSize(dims);
        }
    }

    @Test
    void rejectsNonFiniteValues() {
        for (float bad : new float[]{Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
            float[] v = valid();
            v[17] = bad;
            assertThatThrownBy(() -> EmbeddingVectors.validate(v))
                    .isInstanceOfSatisfying(EmbeddingValidationException.class, e -> {
                        assertThat(e.code()).isEqualTo(Code.EMBEDDING_NON_FINITE_VALUE);
                        assertThat(e.getMessage()).contains("index 17");
                    });
        }
    }

    @Test
    void rejectsZeroNormVectors() {
        assertThatThrownBy(() -> EmbeddingVectors.validate(new float[SchemaContract.EMBEDDING_DIMENSIONS]))
                .isInstanceOfSatisfying(EmbeddingValidationException.class, e -> assertThat(e.code()).isEqualTo(Code.EMBEDDING_ZERO_NORM));
    }

    @Test
    void rejectsValuesTheHalfvecIndexCannotHold() {
        float[] overflow = valid();
        overflow[3] = 70000f;
        assertThatThrownBy(() -> EmbeddingVectors.validate(overflow))
                .isInstanceOfSatisfying(EmbeddingValidationException.class, e -> assertThat(e.code()).isEqualTo(Code.EMBEDDING_HALFVEC_OVERFLOW));

        float[] boundary = valid();
        boundary[3] = 65504f;
        EmbeddingVectors.validate(boundary);

        float[] underflow = new float[SchemaContract.EMBEDDING_DIMENSIONS];
        Arrays.fill(underflow, 1e-9f);
        assertThatThrownBy(() -> EmbeddingVectors.validate(underflow))
                .isInstanceOfSatisfying(EmbeddingValidationException.class, e -> assertThat(e.code()).isEqualTo(Code.EMBEDDING_HALFVEC_ZERO_NORM));
    }

    @Test
    void textFormRoundTripsExactlyAndIgnoresTheDefaultLocale() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            float[] v = {0.1f, -1.5e-7f, 3.4028235e38f, 1f / 3f};
            String text = EmbeddingVectors.toPgVectorText(v);
            assertThat(text).doesNotContain(" ").startsWith("[").endsWith("]");
            String[] parts = text.substring(1, text.length() - 1).split(",");
            assertThat(parts).hasSize(4);
            for (int i = 0; i < v.length; i++) {
                assertThat(Float.floatToIntBits(Float.parseFloat(parts[i]))).isEqualTo(Float.floatToIntBits(v[i]));
            }
        } finally {
            Locale.setDefault(previous);
        }
    }
}
