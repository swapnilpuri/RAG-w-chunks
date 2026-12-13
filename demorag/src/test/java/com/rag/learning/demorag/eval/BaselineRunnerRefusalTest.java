package com.rag.learning.demorag.eval;

import com.rag.learning.core.embedding.SyntheticHashEmbedder;
import com.rag.learning.core.registry.ContentAddressedId;
import com.rag.learning.demorag.config.ProviderProperties;
import com.rag.learning.demorag.strategy.StrategyExecutor;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * ADR-0008 §1: with {@code rag.provider.cloud-enabled=false} (the default) the baseline runner refuses an
 * embedding profile that resolves to a cloud provider before executing any strategy; the synthetic profile passes
 * the check.
 */
class BaselineRunnerRefusalTest {

    final StrategyExecutor executor = mock(StrategyExecutor.class);
    final BaselineRunner runner = new BaselineRunner(executor, List.of(), new ProviderProperties());

    static BaselineRunner.Inputs inputs(ContentAddressedId profile) {
        return new BaselineRunner.Inputs(List.of(new BaselineQuestion("q", "what?", Set.of("a.md"), true)), "d", "0",
                List.of(), profile, "fp", 1L, 10);
    }

    @Test
    void aCloudEmbeddingProfileIsRefusedWhileCloudCallsAreDisabled() {
        assertThat(new ProviderProperties().isCloudEnabled()).isFalse();
        ContentAddressedId cloud = ContentAddressedId.of(ContentAddressedId.Kind.EMBEDDING, "gemini-embedding-001-3072",
                Map.of("provider", "google-genai", "model", "gemini-embedding-001", "dimensions", 3072));
        assertThatThrownBy(() -> runner.run(inputs(cloud))).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("refuses a cloud embedding profile");
        verifyNoInteractions(executor);
    }

    @Test
    void theSyntheticProfilePassesTheCheck() {
        BaselineRunner.Report report = runner.run(inputs(new SyntheticHashEmbedder(3072, 1L).profile()));
        assertThat(report.results()).isEmpty();
        assertThat(report.deterministicSection()).contains("(synthetic)");
    }
}
