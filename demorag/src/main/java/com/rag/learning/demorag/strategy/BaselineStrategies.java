package com.rag.learning.demorag.strategy;

import com.rag.learning.demorag.config.RetrievalProperties;
import com.rag.learning.demorag.service.EnhancedRagService;
import com.rag.learning.demorag.service.RagAnswer;
import com.rag.learning.demorag.service.RagPipeline;
import com.rag.learning.demorag.service.RagQuery;
import com.rag.learning.demorag.service.RagRetrieval;
import com.rag.learning.demorag.service.RagService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The two built-in strategies (ADR-0005 §4): the existing Basic and Enhanced pipelines, unchanged. Their
 * parameters are the effective {@code rag.retrieval.*} values.
 */
@Configuration(proxyBeanMethods = false)
public class BaselineStrategies {

    public static final String DENSE = "baseline-dense";
    public static final String ADJACENT = "baseline-adjacent";

    @Bean
    RetrievalStrategy baselineDenseStrategy(RagService basic, RetrievalProperties retrieval) {
        return new Builtin(DENSE, RagPipeline.Strategy.BASIC.id(), "basic", "DENSE", retrieval, false) {
            @Override
            public RagAnswer answer(RagQuery query) {
                return basic.answer(query);
            }

            @Override
            public RagRetrieval retrieve(RagQuery query) {
                return basic.retrieve(query);
            }

            @Override
            public RagAnswer answer(RagQuery query, java.util.function.Consumer<String> onToken) {
                return basic.answer(query, onToken);
            }
        };
    }

    @Bean
    RetrievalStrategy baselineAdjacentStrategy(EnhancedRagService enhanced, RetrievalProperties retrieval) {
        return new Builtin(ADJACENT, RagPipeline.Strategy.ENHANCED.id(), "enhanced", "DENSE_ADJACENT", retrieval, true) {
            @Override
            public RagAnswer answer(RagQuery query) {
                return enhanced.answer(query);
            }

            @Override
            public RagRetrieval retrieve(RagQuery query) {
                return enhanced.retrieve(query);
            }

            @Override
            public RagAnswer answer(RagQuery query, java.util.function.Consumer<String> onToken) {
                return enhanced.answer(query, onToken);
            }
        };
    }

    /** The shared retrieval parameters of the built-in strategies. */
    static Map<String, Object> retrievalParameters(RetrievalProperties retrieval, boolean adjacent) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("topK", retrieval.getTopK());
        p.put("similarityThreshold", retrieval.getSimilarityThreshold());
        p.put("mode", retrieval.getMode());
        p.put("candidates", retrieval.getCandidates());
        p.put("efSearch", retrieval.getEfSearch());
        p.put("fallbackToExact", retrieval.isFallbackToExact());
        if (adjacent) {
            p.put("adjacentWindow", retrieval.isFetchAdjacentChunks() ? retrieval.getAdjacentChunkCount() : 0);
        }
        return p;
    }

    private abstract static class Builtin implements RetrievalStrategy {
        private final String name;
        private final String legacyId;
        private final String service;
        private final String type;
        private final Map<String, Object> parameters;

        Builtin(String name, String legacyId, String service, String type, RetrievalProperties retrieval, boolean adjacent) {
            this.name = name;
            this.legacyId = legacyId;
            this.service = service;
            this.type = type;
            this.parameters = Map.copyOf(retrievalParameters(retrieval, adjacent));
        }

        @Override public String name() { return name; }
        @Override public String legacyId() { return legacyId; }
        @Override public String service() { return service; }
        @Override public String type() { return type; }
        @Override public Map<String, Object> parameters() { return parameters; }
    }
}
