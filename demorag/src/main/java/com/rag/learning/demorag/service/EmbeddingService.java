package com.rag.learning.demorag.service;

import com.rag.learning.demorag.config.EmbeddingConfig;
import com.rag.learning.core.embedding.EmbeddingClientSettings;
import com.rag.learning.core.embedding.GeminiEmbeddingClient;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;

/**
 * Spring adapter over the project's single embedding implementation, {@link GeminiEmbeddingClient} in
 * {@code rag-core} (M2, ADR-0003, ARCH-003). This class keeps its package and public API so that existing
 * callers and accepted tests are unchanged; it contains no HTTP code of its own (EmbeddingArchitectureTest).
 */
@Service
public class EmbeddingService {

    private final GeminiEmbeddingClient client;

    public EmbeddingService(EmbeddingConfig config) {
        this.client = new GeminiEmbeddingClient(settings(config));
    }

    static EmbeddingClientSettings settings(EmbeddingConfig config) {
        EmbeddingConfig.GeminiConfig gemini = config.getGemini();
        return new EmbeddingClientSettings(config.getDimension(), config.getMaxInputLength(), config.getBatchSize(),
                gemini.getApiKey(), gemini.getApiUrl(), gemini.getConnectTimeout(), gemini.getReadTimeout(),
                gemini.getWriteTimeout(), gemini.getMaxRetries(), gemini.getRetryDelayMs());
    }

    /**
     * The embedding profile a configuration generates vectors with, without creating a client (the strategy
     * registry versions strategies with it; ADR-0005).
     */
    public static com.rag.learning.core.registry.ContentAddressedId profileOf(EmbeddingConfig config) {
        return com.rag.learning.core.embedding.EmbeddingProfiles.gemini(settings(config));
    }

    /** The embedding profile of the generated vectors (see {@link GeminiEmbeddingClient#profile()}). */
    public com.rag.learning.core.registry.ContentAddressedId profile() {
        return client.profile();
    }

    /** One embedding (see {@link GeminiEmbeddingClient#generateEmbedding(String)}). */
    public float[] generateEmbedding(String text) throws IOException {
        return client.generateEmbedding(text);
    }

    /** Embeddings of several texts, in order. */
    public List<float[]> generateEmbeddings(List<String> texts) throws IOException {
        return client.generateEmbeddings(texts);
    }

    /** Dimension, input limit and endpoint (no key). */
    public String getConfigurationInfo() {
        return client.configurationInfo();
    }
}
