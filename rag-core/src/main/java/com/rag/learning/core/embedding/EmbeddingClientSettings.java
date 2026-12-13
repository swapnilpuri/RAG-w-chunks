package com.rag.learning.core.embedding;

/**
 * Settings of {@link GeminiEmbeddingClient}. The services bind them from their {@code embedding.*}
 * configuration properties, which validate the bounds at startup.
 */
public record EmbeddingClientSettings(int dimension, int maxInputLength, int batchSize, String apiKey,
                                      String apiUrl, int connectTimeoutMs, int readTimeoutMs, int writeTimeoutMs,
                                      int maxRetries, int retryDelayMs) {

    @Override
    public String toString() {
        // Never print the key.
        return "EmbeddingClientSettings[dimension=" + dimension + ", maxInputLength=" + maxInputLength
                + ", batchSize=" + batchSize + ", apiUrl=" + apiUrl + ", apiKey=" + (apiKey == null ? "unset" : "set")
                + "]";
    }
}
