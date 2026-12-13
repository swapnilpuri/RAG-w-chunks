package com.rag.learning.core.embedding;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The single HTTP embedding implementation of the project (M2, ADR-0003, ARCH-003). Both services used to
 * carry byte-identical copies of this code in their {@code EmbeddingService}; they now keep that class as a
 * thin Spring adapter that delegates here, so the query and ingestion paths embed through one implementation.
 *
 * <p>Behaviour is unchanged from the accepted copies: input truncated to {@code maxInputLength} characters,
 * up to {@code maxRetries} retries with a linear back-off, the API key sent in the {@code x-goog-api-key}
 * header and never in the URL (M1.4, SEC-006b), and provider error bodies never logged, only their size
 * (M1.4, SEC-003). Whether a call may happen at all is decided by the callers' gates (FR-MDL-013:
 * {@code ProviderGateway} in the query service, the {@code TextEmbedder} gate in ingestion).
 */
public class GeminiEmbeddingClient {

    private static final Logger log = LoggerFactory.getLogger(GeminiEmbeddingClient.class);
    private static final MediaType JSON = MediaType.get("application/json");

    private final EmbeddingClientSettings settings;
    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public GeminiEmbeddingClient(EmbeddingClientSettings settings) {
        this.settings = settings;
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(settings.connectTimeoutMs(), TimeUnit.MILLISECONDS)
                .readTimeout(settings.readTimeoutMs(), TimeUnit.MILLISECONDS)
                .writeTimeout(settings.writeTimeoutMs(), TimeUnit.MILLISECONDS)
                .build();
        log.info("Gemini embedding client initialized: dimension {}, API URL {}", settings.dimension(),
                settings.apiUrl());
    }

    public EmbeddingClientSettings settings() {
        return settings;
    }

    /** One embedding. Blank text is refused; long text is truncated to {@code maxInputLength} characters. */
    public float[] generateEmbedding(String text) throws IOException {
        if (text == null || text.trim().isEmpty()) {
            throw new IllegalArgumentException("Text cannot be empty");
        }
        log.debug("Generating embedding for text of length {}", text.length());
        return withRetry(truncate(text, settings.maxInputLength()));
    }

    /** Embeddings of several texts, in order, processed in batches of {@code batchSize}. */
    public List<float[]> generateEmbeddings(List<String> texts) throws IOException {
        List<float[]> embeddings = new ArrayList<>(texts.size());
        int batchSize = settings.batchSize();
        for (int i = 0; i < texts.size(); i += batchSize) {
            int end = Math.min(i + batchSize, texts.size());
            log.debug("Processing batch {}/{}", (i / batchSize) + 1, (texts.size() + batchSize - 1) / batchSize);
            for (String text : texts.subList(i, end)) {
                embeddings.add(generateEmbedding(text));
            }
        }
        return embeddings;
    }

    /** Dimension, input limit and endpoint (no key). */
    public String configurationInfo() {
        return String.format("Dimension: %d, Max Input: %d chars, API: %s", settings.dimension(),
                settings.maxInputLength(), settings.apiUrl());
    }

    private float[] withRetry(String text) throws IOException {
        int retries = 0;
        Exception lastException = null;
        while (retries <= settings.maxRetries()) {
            try {
                return call(text);
            } catch (Exception e) {
                lastException = e;
                retries++;
                if (retries <= settings.maxRetries()) {
                    log.warn("Gemini API call failed (attempt {}/{}): {}. Retrying...", retries, settings.maxRetries(),
                            e.getMessage());
                    try {
                        Thread.sleep((long) settings.retryDelayMs() * retries);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Interrupted while retrying", ie);
                    }
                }
            }
        }
        throw new IOException("Failed to generate Gemini embedding after " + settings.maxRetries() + " retries",
                lastException);
    }

    private float[] call(String text) throws IOException {
        Request request = buildRequest(requestBody(text));
        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                long errorBytes = response.body() != null ? response.body().bytes().length : 0;
                log.error("Gemini API error: HTTP {} ({} byte error body, not logged)", response.code(), errorBytes);
                throw new IOException("Gemini API request failed: HTTP " + response.code());
            }
            return parse(response.body().string());
        }
    }

    /** The embedding request; the key is sent as the {@code x-goog-api-key} header (M1.4, SEC-006b). */
    public Request buildRequest(String requestBody) {
        String apiKey = settings.apiKey();
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("embedding.gemini.api-key is not configured");
        }
        return new Request.Builder()
                .url(settings.apiUrl())
                .post(RequestBody.create(requestBody, JSON))
                .addHeader("Content-Type", "application/json")
                .addHeader("x-goog-api-key", apiKey)
                .build();
    }

    /** The embedding profile of this client's vectors (ADR-0005, FR-EMB-004). */
    public com.rag.learning.core.registry.ContentAddressedId profile() {
        return EmbeddingProfiles.gemini(settings);
    }

    /** The request body; the model is part of the URL, not of the body. */
    String requestBody(String text) throws IOException {
        return "{\"content\": {\"parts\": [{\"text\": " + objectMapper.writeValueAsString(text) + "}]}}";
    }

    float[] parse(String responseBody) throws IOException {
        JsonNode values = objectMapper.readTree(responseBody).path("embedding").path("values");
        if (values.isMissingNode() || !values.isArray()) {
            throw new IOException("Invalid response format from Gemini API");
        }
        float[] embedding = new float[values.size()];
        for (int i = 0; i < embedding.length; i++) {
            embedding[i] = (float) values.get(i).asDouble();
        }
        if (embedding.length != settings.dimension()) {
            log.warn("Expected {} dimensions but got {}", settings.dimension(), embedding.length);
        }
        log.debug("Generated Gemini embedding with {} dimensions", embedding.length);
        return embedding;
    }

    private static String truncate(String text, int maxChars) {
        if (text.length() <= maxChars) {
            return text;
        }
        log.warn("Truncating text from {} to {} characters", text.length(), maxChars);
        return text.substring(0, maxChars);
    }
}
