package com.rag.learning.demorag.retrieval;

import java.util.Arrays;

import com.rag.learning.db.contract.EmbeddingValidationException;
import com.rag.learning.db.contract.EmbeddingValidationException.Code;
import com.rag.learning.demorag.config.RetrievalProperties;
import com.rag.learning.demorag.service.ChunkRetrievalService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * M1.1-C (DEF-004, AC-M1.1-05): a malformed query embedding is rejected with a classified
 * {@link EmbeddingValidationException} before any database access; it is never truncated, padded or
 * re-requested. (The same validation guards ingestion before persistence; see IngestionDatabaseIT.)
 */
class QueryEmbeddingValidationTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
    private final ChunkRetrievalService service = new ChunkRetrievalService(jdbc, new RetrievalProperties(), tx);

    private void assertRejected(float[] vector, Code code) {
        assertThatThrownBy(() -> service.retrieve(vector))
                .isInstanceOf(EmbeddingValidationException.class)
                .satisfies(e -> org.assertj.core.api.Assertions.assertThat(((EmbeddingValidationException) e).code())
                        .isEqualTo(code));
        verifyNoInteractions(jdbc, tx);
    }

    private static float[] filled(int dimensions, float value) {
        float[] v = new float[dimensions];
        Arrays.fill(v, value);
        return v;
    }

    @Test
    void rejectsAMissingVector() {
        assertRejected(null, Code.EMBEDDING_MISSING);
    }

    @Test
    void rejectsAWrongDimensionWithoutAdjustingIt() {
        assertRejected(filled(768, 0.1f), Code.EMBEDDING_DIMENSION_MISMATCH);
        assertRejected(filled(3073, 0.1f), Code.EMBEDDING_DIMENSION_MISMATCH);
    }

    @Test
    void rejectsNonFiniteValues() {
        float[] nan = filled(3072, 0.1f);
        nan[17] = Float.NaN;
        assertRejected(nan, Code.EMBEDDING_NON_FINITE_VALUE);
        float[] inf = filled(3072, 0.1f);
        inf[0] = Float.POSITIVE_INFINITY;
        assertRejected(inf, Code.EMBEDDING_NON_FINITE_VALUE);
    }

    @Test
    void rejectsZeroVectorsAndValuesOutsideTheHalfPrecisionRange() {
        assertRejected(filled(3072, 0f), Code.EMBEDDING_ZERO_NORM);
        float[] overflow = filled(3072, 0.1f);
        overflow[5] = 70000f;
        assertRejected(overflow, Code.EMBEDDING_HALFVEC_OVERFLOW);
        assertRejected(filled(3072, 1e-9f), Code.EMBEDDING_HALFVEC_ZERO_NORM);
    }
}
