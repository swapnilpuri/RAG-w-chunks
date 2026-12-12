package com.rag.learning.demorag.retrieval;

import java.lang.reflect.Field;

import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.demorag.config.EmbeddingConfig;
import com.rag.learning.demorag.config.EmbeddingDimensionGuard;
import com.rag.learning.demorag.service.ChunkResult;
import com.rag.learning.demorag.service.ChunkRetrievalService;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * M1.1-C (HD-01, DEF-004): one metric (cosine) and one dimension (3072) everywhere in retrieval. The
 * database-backed behaviour is covered by RetrievalCorrectnessIT; this pins the static contract.
 */
class RetrievalContractTest {

    private static String sql(String name) throws Exception {
        Field f = ChunkRetrievalService.class.getDeclaredField(name);
        f.setAccessible(true);
        return (String) f.get(null);
    }

    @Test
    void stageOneUsesTheCosineHalfvecIndexExpressionAndStageTwoTheFullPrecisionColumn() throws Exception {
        assertThat(sql("ANN_CANDIDATES_SQL"))
                .contains("(x.embedding::halfvec(3072)) <=> ?::halfvec(3072)").contains("LIMIT ?")
                // M3.2 (ADR-0007): the scope predicate wraps the unchanged index-ordered scan (SA-M3-06).
                .contains("dc.kb_id = ANY (?::varchar[])").contains("a.subject = ?");
        assertThat(sql("ANN_SETTINGS_SQL"))
                .contains("set_config('hnsw.ef_search', ?, true)").contains("set_config('plan_cache_mode', 'force_custom_plan', true)");
        assertThat(sql("RERANK_SQL")).contains("dc.embedding <=> ?::vector").contains("ANY (?)")
                .contains("ORDER BY r.distance, r.id COLLATE \"C\"").contains("<> 'NaN'");
        assertThat(sql("EXACT_SQL")).contains("dc.embedding <=> ?::vector").contains("ORDER BY r.distance, r.id COLLATE \"C\"");
        for (String name : new String[] {"ANN_CANDIDATES_SQL", "RERANK_SQL", "EXACT_SQL"}) {
            assertThat(sql(name)).as(name).doesNotContain("<#>").doesNotContain("<->");
        }
    }

    @Test
    void oneSnapshotPinnedSettingsAndADefinitionAwareIndexCheck() throws Exception {
        // REV-B1-04: the first statement locks both tables (before any snapshot is taken).
        assertThat(sql("LOCK_SQL")).isEqualTo("LOCK TABLE document_master, document_chunks IN ACCESS SHARE MODE");
        // REV-B1-03: iterative scans pinned (strict order), transaction-local; underfill counts only indexable rows.
        assertThat(sql("ANN_SETTINGS_SQL")).contains("set_config('hnsw.iterative_scan', 'strict_order', true)");
        assertThat(sql("USABLE_ROWS_SQL")).contains("embedding IS NOT NULL")
                .contains("l2_norm(dc.embedding::halfvec(3072)) > 0").contains("LIMIT ?");
        // REV-B1-05: the definition, the owning table and rival vector indexes, not only name and flags.
        assertThat(sql("ANN_INDEX_STATE_SQL")).contains("pg_get_indexdef(i.indexrelid)")
                .contains("i.indrelid = 'public.document_chunks'::regclass").contains("('hnsw', 'ivfflat')")
                .contains("indisvalid AND i.indisready");
        assertThat(java.util.Set.of(ChunkRetrievalService.FALLBACK_ANN_INDEX_UNAVAILABLE,
                ChunkRetrievalService.FALLBACK_ANN_INDEX_DEFINITION_MISMATCH,
                ChunkRetrievalService.FALLBACK_ANN_CANDIDATE_UNDERFILL)).hasSize(3);
    }

    @Test
    void similarityIsOneMinusCosineDistance() {
        ChunkResult chunk = new ChunkResult();
        assertThat(chunk.getSimilarity()).isEqualTo(0.0);
        chunk.setDistance(0.25);
        assertThat(chunk.getSimilarity()).isEqualTo(0.75);
        chunk.setDistance(1.6);
        assertThat(chunk.getSimilarity()).isCloseTo(-0.6, org.assertj.core.data.Offset.offset(1e-12));
    }

    @Test
    void theEmbeddingDimensionIsTheSchemaContractDimension() {
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            EmbeddingConfig config = new EmbeddingConfig();
            assertThat(config.getDimension()).isEqualTo(SchemaContract.EMBEDDING_DIMENSIONS).isEqualTo(3072);
            assertThat(config.isDimensionAuthoritative()).isTrue();
            config.setDimension(768);
            assertThat(factory.getValidator().validateProperty(config, "dimensionAuthoritative"))
                    .singleElement().extracting(v -> v.getMessage()).asString().contains("3072");
        }
        new EmbeddingDimensionGuard(3072);
        assertThatThrownBy(() -> new EmbeddingDimensionGuard(1536)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("3072");
    }
}
