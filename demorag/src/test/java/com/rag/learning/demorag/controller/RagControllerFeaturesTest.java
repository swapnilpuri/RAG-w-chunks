package com.rag.learning.demorag.controller;

import com.rag.learning.demorag.config.RetrievalProperties;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The ask-enhanced feature flags follow the effective configuration (REV-B2B-07, DEF-019). */
class RagControllerFeaturesTest {

    static RetrievalProperties retrieval(boolean fetchAdjacent, int count) {
        RetrievalProperties p = new RetrievalProperties();
        p.setFetchAdjacentChunks(fetchAdjacent);
        p.setAdjacentChunkCount(count);
        return p;
    }

    @Test
    void theDefaultConfigurationReportsEveryFeature() {
        assertThat(RagController.enhancedFeatures(new RetrievalProperties())).isEqualTo(Map.of(
                "adjacentChunks", true, "contextOptimization", true, "deduplication", true));
    }

    @Test
    void disabledAdjacencyIsReportedAccurately() {
        Map<String, Boolean> expected = Map.of("adjacentChunks", false, "contextOptimization", true, "deduplication", false);
        assertThat(RagController.enhancedFeatures(retrieval(false, 1))).isEqualTo(expected);
        assertThat(RagController.enhancedFeatures(retrieval(true, 0))).as("a window of zero fetches nothing").isEqualTo(expected);
        assertThat(RagController.enhancedFeatures(retrieval(false, 0))).isEqualTo(expected);
    }

    @Test
    void theFieldNamesAndOrderAreUnchanged() {
        assertThat(RagController.enhancedFeatures(retrieval(true, 2)).keySet())
                .containsExactly("adjacentChunks", "contextOptimization", "deduplication");
    }
}
