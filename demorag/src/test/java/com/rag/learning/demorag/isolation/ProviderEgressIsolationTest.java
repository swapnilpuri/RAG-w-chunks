package com.rag.learning.demorag.isolation;

import com.rag.learning.demorag.config.EmbeddingConfig;
import com.rag.learning.demorag.service.EmbeddingService;
import com.rag.learning.demorag.support.HermeticInetAddressResolverProvider;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * TEST-003 / AC-M1.4-04: provider egress is denied at the network boundary of the test JVM, and the
 * custom embedding client only ever talks to the endpoint the configuration gives it.
 *
 * <p>No real provider endpoint is contacted: the denial happens inside the JVM before any DNS query
 * or socket, and the positive case uses a local sentinel HTTP server on the loopback interface.
 */
class ProviderEgressIsolationTest {

    private static final List<String> PROVIDER_HOSTS = List.of(
            "generativelanguage.googleapis.com",
            "aiplatform.googleapis.com",
            "us-central1-aiplatform.googleapis.com",
            "oauth2.googleapis.com");

    @Test
    void providerHostNamesCannotBeResolved() throws Exception {
        InetAddress.getByName("localhost"); // forces the JVM to load its resolver
        assertThat(HermeticInetAddressResolverProvider.isInstalled())
                .as("the test-only resolver must be the JVM resolver")
                .isTrue();
        assertThat(InetAddress.getByName("localhost").isLoopbackAddress()).isTrue();

        // A never-seen name reaches the resolver (no JDK negative-cache entry yet) and carries the marker.
        String probe = "hermetic-probe-" + System.nanoTime() + ".invalid";
        assertThatThrownBy(() -> InetAddress.getAllByName(probe))
                .isInstanceOf(UnknownHostException.class)
                .hasMessageContaining(HermeticInetAddressResolverProvider.MARKER);

        // Repeated lookups may be answered from the JDK negative cache (networkaddress.cache.negative.ttl),
        // which only ever holds failures produced by this resolver, so the marker is asserted through
        // the resolver's own record rather than through the exception message.
        for (String host : PROVIDER_HOSTS) {
            assertThatThrownBy(() -> InetAddress.getAllByName(host)).isInstanceOf(UnknownHostException.class);
        }
        assertThat(HermeticInetAddressResolverProvider.deniedHosts()).containsAll(PROVIDER_HOSTS);
    }

    @Test
    void realEmbeddingClientCannotReachTheConfiguredProductionEndpoint() throws Exception {
        InetAddress.getByName("localhost");
        assertThat(HermeticInetAddressResolverProvider.isInstalled()).isTrue();

        String productionUrl = PropertiesLoaderUtils
                .loadProperties(new ClassPathResource("application.properties"))
                .getProperty("embedding.gemini.api-url");
        assertThat(URI.create(productionUrl).getHost()).isEqualTo("generativelanguage.googleapis.com");

        EmbeddingService client = new EmbeddingService(config(productionUrl));
        assertThatThrownBy(() -> client.generateEmbedding("hermetic egress probe"))
                .isInstanceOf(IOException.class)
                .rootCause()
                .isInstanceOf(UnknownHostException.class)
                .hasMessageContaining("generativelanguage.googleapis.com");
        assertThat(HermeticInetAddressResolverProvider.deniedHosts()).contains("generativelanguage.googleapis.com");
    }

    @Test
    void embeddingClientUsesOnlyTheConfiguredLocalSentinel() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        HttpServer sentinel = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        sentinel.createContext("/sentinel", exchange -> {
            requests.incrementAndGet();
            byte[] body = "{\"embedding\":{\"values\":[0.25,0.5,0.75]}}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        sentinel.start();
        try {
            String url = "http://127.0.0.1:" + sentinel.getAddress().getPort() + "/sentinel";
            float[] vector = new EmbeddingService(config(url)).generateEmbedding("hermetic sentinel probe");
            assertThat(vector).containsExactly(0.25f, 0.5f, 0.75f);
            assertThat(requests).hasValue(1);
        } finally {
            sentinel.stop(0);
        }
    }

    private static EmbeddingConfig config(String apiUrl) {
        EmbeddingConfig.GeminiConfig gemini = new EmbeddingConfig.GeminiConfig();
        gemini.setApiKey("hermetic-test-dummy-not-a-key");
        gemini.setApiUrl(apiUrl);
        gemini.setConnectTimeout(1000);
        gemini.setReadTimeout(1000);
        gemini.setWriteTimeout(1000);
        gemini.setMaxRetries(0);
        gemini.setRetryDelayMs(100);
        EmbeddingConfig config = new EmbeddingConfig();
        config.setDimension(3);
        config.setMaxInputLength(10000);
        config.setBatchSize(1);
        config.setGemini(gemini);
        return config;
    }
}
