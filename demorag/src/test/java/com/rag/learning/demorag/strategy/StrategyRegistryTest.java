package com.rag.learning.demorag.strategy;

import com.rag.learning.core.registry.ContentAddressedId;
import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.config.EmbeddingConfig;
import com.rag.learning.demorag.registry.ConfigurationRegistrar;
import com.rag.learning.demorag.service.RagAnswer;
import com.rag.learning.demorag.service.RagQuery;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/** ADR-0005 §1, §5 and NFR-EXT-001: versioned, unique, resolvable strategies. */
class StrategyRegistryTest {

    record Sample(String name, String legacyId, String type, Map<String, Object> parameters) implements RetrievalStrategy {
        @Override
        public RagAnswer answer(RagQuery query) {
            throw new UnsupportedOperationException();
        }
    }

    static StrategyRegistry registry(RetrievalStrategy... strategies) {
        return new StrategyRegistry(List.of(strategies), embeddingConfig(),
                new ConfigurationRegistrar(mock(JdbcTemplate.class)));
    }

    static EmbeddingConfig embeddingConfig() {
        EmbeddingConfig.GeminiConfig gemini = new EmbeddingConfig.GeminiConfig();
        gemini.setApiKey("hermetic-test-dummy-not-a-key");
        gemini.setApiUrl("https://example.invalid/v1beta/models/gemini-embedding-001:embedContent");
        EmbeddingConfig config = new EmbeddingConfig();
        config.setGemini(gemini);
        return config;
    }

    @Test
    void theVersionIsContentAddressedOverTypeParametersAndEmbeddingProfile() {
        Sample a = new Sample("sample", "sample-v1", "DENSE", Map.of("topK", 5));
        String profile = ContentAddressedId.of(ContentAddressedId.Kind.EMBEDDING, "p", Map.of("m", "x")).id();
        ContentAddressedId v1 = StrategyRegistry.version(a, profile);
        assertThat(v1.id()).matches("strategy:sample:[0-9a-f]{16}");
        assertThat(v1.canonicalBody()).isEqualTo("{\"embeddingProfile\":\"" + profile
                + "\",\"parameters\":{\"topK\":5},\"type\":\"DENSE\"}");
        assertThat(StrategyRegistry.version(new Sample("sample", "sample-v1", "DENSE", Map.of("topK", 5)), profile))
                .as("the same configuration is the same version").isEqualTo(v1);
        assertThat(StrategyRegistry.version(new Sample("sample", "sample-v1", "DENSE", Map.of("topK", 6)), profile).id())
                .as("a parameter change is a new version").isNotEqualTo(v1.id());
        assertThat(StrategyRegistry.version(a, ContentAddressedId.of(ContentAddressedId.Kind.EMBEDDING, "q",
                Map.of("m", "x")).id()).id()).as("another embedding profile is a new version").isNotEqualTo(v1.id());
    }

    @Test
    void resolvesByNameAndByFullIdAndRefusesUnknownStrategies() {
        Sample a = new Sample("sample-a", "a-v1", "DENSE", Map.of());
        Sample b = new Sample("sample-b", "b-v1", "DENSE", Map.of("k", true));
        StrategyRegistry registry = registry(a, b);
        StrategyRegistry.Entry entry = registry.resolve("sample-b");
        assertThat(entry.strategy()).isSameAs(b);
        assertThat(registry.resolve(entry.configId())).isEqualTo(entry);
        assertThat(entry.embeddingProfileId()).startsWith("embedding:gemini-embedding-001:");
        assertThat(registry.entries()).extracting(StrategyRegistry.Entry::name).containsExactly("sample-a", "sample-b");
        for (String unknown : new String[] {"nope", "strategy:sample-b:0000000000000000", "", null}) {
            assertThatThrownBy(() -> registry.resolve(unknown)).isInstanceOfSatisfying(RagPipelineException.class,
                    e -> assertThat(e.code()).isEqualTo(RagErrorCode.INVALID_REQUEST));
        }
    }

    @Test
    void duplicateOrInvalidStrategiesFailTheStart() {
        assertThatThrownBy(() -> registry(new Sample("same", "a-v1", "DENSE", Map.of()),
                new Sample("same", "b-v1", "DENSE", Map.of()))).hasMessageContaining("two retrieval strategies");
        assertThatThrownBy(() -> registry(new Sample("one", "x-v1", "DENSE", Map.of()),
                new Sample("two", "x-v1", "DENSE", Map.of()))).hasMessageContaining("share the v1 strategyId");
        assertThatThrownBy(() -> registry(new Sample("Not Valid", "x-v1", "DENSE", Map.of())))
                .hasMessageContaining("invalid retrieval strategy name");
        assertThatThrownBy(() -> registry(new Sample("ok", "x-v1", " ", Map.of()))).hasMessageContaining("a type");
        assertThatThrownBy(() -> registry(new Sample("ok", "x-v1", "DENSE", Map.of("bad", new Object()))))
                .hasMessageContaining("unsupported parameters");
    }

    @Test
    void theBuiltInStrategiesKeepTheirV1IdentityAndVersionTheEffectiveRetrievalSettings() {
        com.rag.learning.demorag.config.RetrievalProperties retrieval = new com.rag.learning.demorag.config.RetrievalProperties();
        Map<String, Object> dense = BaselineStrategies.retrievalParameters(retrieval, false);
        assertThat(dense).containsOnlyKeys("topK", "similarityThreshold", "mode", "candidates", "efSearch", "fallbackToExact");
        assertThat(BaselineStrategies.retrievalParameters(retrieval, true)).containsEntry("adjacentWindow", 1);
        retrieval.setFetchAdjacentChunks(false);
        assertThat(BaselineStrategies.retrievalParameters(retrieval, true)).as("adjacency off is a window of 0")
                .containsEntry("adjacentWindow", 0);
    }
}
