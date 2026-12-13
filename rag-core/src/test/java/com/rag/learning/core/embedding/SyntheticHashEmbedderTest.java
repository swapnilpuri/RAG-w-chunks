package com.rag.learning.core.embedding;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** ADR-0008 §2: deterministic, unit-norm, labelled synthetic, and sensitive to word overlap only. */
class SyntheticHashEmbedderTest {

    static double dot(float[] a, float[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) {
            s += (double) a[i] * b[i];
        }
        return s;
    }

    @Test
    void vectorsAreDeterministicUnitNormAndSeeded() {
        SyntheticHashEmbedder e = new SyntheticHashEmbedder(3072, 7);
        float[] v = e.embed("Payment methods of the gateway");
        assertThat(e.embed("Payment methods of the gateway")).isEqualTo(v);
        assertThat(dot(v, v)).isCloseTo(1.0, org.assertj.core.data.Offset.offset(1e-5));
        assertThat(new SyntheticHashEmbedder(3072, 8).embed("Payment methods of the gateway")).isNotEqualTo(v);
        assertThat(dot(e.embed(""), e.embed("the of and"))).as("featureless text is one fixed unit vector").isEqualTo(1.0);
    }

    @Test
    void sharedWordsRaiseTheSimilarityAndCaseAndStopWordsDoNot() {
        SyntheticHashEmbedder e = new SyntheticHashEmbedder(3072, 7);
        float[] q = e.embed("Which payment methods are supported?");
        assertThat(dot(q, e.embed("The gateway supports these payment methods: cards and UPI.")))
                .isGreaterThan(dot(q, e.embed("Loyalty tiers have point thresholds.")) + 0.2);
        assertThat(e.embed("PAYMENT Methods")).isEqualTo(e.embed("the payment methods"));
    }

    @Test
    void theProfileIsVersionedAndSaysSynthetic() {
        SyntheticHashEmbedder e = new SyntheticHashEmbedder(3072, 7);
        assertThat(e.profile().id()).matches("embedding:synthetic-hash-3072:[0-9a-f]{16}");
        assertThat(e.profile().canonicalBody()).contains("\"provider\":\"synthetic\"", "\"synthetic\":true", "\"seed\":7");
        assertThat(new SyntheticHashEmbedder(3072, 8).profile().id()).isNotEqualTo(e.profile().id());
    }
}
