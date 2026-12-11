package com.rag.learning.db.contract;

import com.rag.learning.db.contract.EmbeddingValidationException.Code;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/**
 * Batch 2B, DEF-017 / AC-M1.3-07 / AC-FR-EMB-006: provider vectors must have L2 norm 1 within 1e-3 at the
 * write and query boundaries. Every structural rule of {@link EmbeddingVectors#validate(float[])} still
 * applies first, and the vector is never rescaled. Synthetic vectors only (HD-16: no live provider).
 */
class EmbeddingUnitNormTest {

    private static float[] unit(long seed) {
        SplittableRandom random = new SplittableRandom(seed);
        double[] raw = new double[SchemaContract.EMBEDDING_DIMENSIONS];
        double sum = 0;
        for (int i = 0; i < raw.length; i++) {
            raw[i] = random.nextDouble() - 0.5;
            sum += raw[i] * raw[i];
        }
        double norm = Math.sqrt(sum);
        float[] v = new float[raw.length];
        for (int i = 0; i < v.length; i++) {
            v[i] = (float) (raw[i] / norm);
        }
        return v;
    }

    private static float[] scaled(float[] v, double factor) {
        float[] out = new float[v.length];
        for (int i = 0; i < v.length; i++) {
            out[i] = (float) (v[i] * factor);
        }
        return out;
    }

    private static Code rejection(float[] v) {
        try {
            EmbeddingVectors.requireUnitNorm(v);
        } catch (EmbeddingValidationException e) {
            return e.code();
        }
        return null;
    }

    @Test
    void acceptsUnitVectorsWithoutModifyingThem() {
        for (long seed = 1; seed <= 20; seed++) {
            float[] v = unit(seed);
            float[] copy = v.clone();
            assertThat(EmbeddingVectors.requireUnitNorm(v)).isCloseTo(1.0, within(1e-6));
            assertThat(v).containsExactly(copy);
        }
    }

    @Test
    void theToleranceIsOnePerMilleOnBothSides() {
        float[] v = unit(7);
        assertThat(rejection(scaled(v, 1.0009))).isNull();
        assertThat(rejection(scaled(v, 0.9991))).isNull();
        assertThat(rejection(scaled(v, 1.0011))).isEqualTo(Code.EMBEDDING_NOT_UNIT_NORM);
        assertThat(rejection(scaled(v, 0.9989))).isEqualTo(Code.EMBEDDING_NOT_UNIT_NORM);
        assertThat(rejection(scaled(v, 2.0))).isEqualTo(Code.EMBEDDING_NOT_UNIT_NORM);
        assertThatThrownBy(() -> EmbeddingVectors.requireUnitNorm(scaled(v, 0.5)))
                .hasMessageContaining("L2 norm is 0.4999").hasMessageContaining("never rescaled");
    }

    @Test
    void structuralRulesStillComeFirst() {
        assertThat(rejection(null)).isEqualTo(Code.EMBEDDING_MISSING);
        assertThat(rejection(new float[768])).isEqualTo(Code.EMBEDDING_DIMENSION_MISMATCH);
        assertThat(rejection(new float[3073])).isEqualTo(Code.EMBEDDING_DIMENSION_MISMATCH);
        assertThat(rejection(new float[SchemaContract.EMBEDDING_DIMENSIONS])).isEqualTo(Code.EMBEDDING_ZERO_NORM);
        for (float bad : new float[] {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY}) {
            float[] v = unit(3);
            v[11] = bad;
            assertThat(rejection(v)).isEqualTo(Code.EMBEDDING_NON_FINITE_VALUE);
        }
        float[] tiny = new float[SchemaContract.EMBEDDING_DIMENSIONS];
        Arrays.fill(tiny, 1e-9f);
        assertThat(rejection(tiny)).isEqualTo(Code.EMBEDDING_HALFVEC_ZERO_NORM);
    }

    @Test
    void aValidButNonUnitVectorPassesTheStructuralCheckOnly() {
        float[] v = scaled(unit(9), 3.0);
        EmbeddingVectors.validate(v);
        assertThat(rejection(v)).isEqualTo(Code.EMBEDDING_NOT_UNIT_NORM);
    }
}
