package com.rag.learning.core.embedding;

import okhttp3.Request;
import okio.Buffer;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The single embedding implementation (ARCH-003): request shape, key handling and parsing, without network. */
class GeminiEmbeddingClientTest {

    private static EmbeddingClientSettings settings(String key) {
        return new EmbeddingClientSettings(3, 10, 2, key, "http://127.0.0.1:1/v1beta/models/m:embedContent",
                1000, 1000, 1000, 0, 100);
    }

    @Test
    void sendsTheKeyInTheHeaderNeverInTheUrl() throws IOException {
        GeminiEmbeddingClient client = new GeminiEmbeddingClient(settings("secret-key-value"));
        Request request = client.buildRequest(client.requestBody("hello \"world\""));
        assertThat(request.header("x-goog-api-key")).isEqualTo("secret-key-value");
        assertThat(request.url().toString()).doesNotContain("secret-key-value").doesNotContain("key=");
        Buffer body = new Buffer();
        request.body().writeTo(body);
        assertThat(body.readUtf8()).isEqualTo("{\"content\": {\"parts\": [{\"text\": \"hello \\\"world\\\"\"}]}}");
    }

    @Test
    void refusesAMissingKeyAndBlankText() {
        GeminiEmbeddingClient client = new GeminiEmbeddingClient(settings(" "));
        assertThatThrownBy(() -> client.buildRequest("{}")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> client.generateEmbedding("  ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.generateEmbedding(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void parsesValuesAndRejectsMalformedResponses() throws IOException {
        GeminiEmbeddingClient client = new GeminiEmbeddingClient(settings("k"));
        assertThat(client.parse("{\"embedding\":{\"values\":[0.5,-1,2.25]}}")).containsExactly(0.5f, -1f, 2.25f);
        assertThatThrownBy(() -> client.parse("{\"error\":{}}")).isInstanceOf(IOException.class);
    }

    @Test
    void settingsNeverPrintTheKey() {
        assertThat(settings("secret-key-value").toString()).doesNotContain("secret-key-value").contains("apiKey=set");
    }
}
