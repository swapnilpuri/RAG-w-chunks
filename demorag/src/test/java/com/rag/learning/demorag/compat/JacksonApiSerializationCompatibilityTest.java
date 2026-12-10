package com.rag.learning.demorag.compat;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SEC-004a (CP-2A-03): Spring Boot 4 serialises HTTP payloads with Jackson 3. For the payload shapes of the
 * /api/rag/v1 endpoints (maps of strings, numbers, booleans and a nested map, built exactly as RagController
 * builds them), the Boot-configured Jackson 3 mapper writes byte-identical JSON to Jackson 2, and it reads
 * the POST request body into {@code Map<String, String>} the same way, including the boolean-to-string
 * coercion of {@code "enhanced": true}.
 *
 * <p>The Jackson 2 reference mapper carries the Spring Boot 3 defaults that could matter
 * (Jackson2ObjectMapperBuilder: no timestamps for dates, unknown properties ignored, no default view
 * inclusion); none of them affects these shapes.
 */
class JacksonApiSerializationCompatibilityTest {

    private static final com.fasterxml.jackson.databind.ObjectMapper JACKSON2_BOOT3_DEFAULTS = JsonMapper.builder()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .disable(MapperFeature.DEFAULT_VIEW_INCLUSION)
            .build();

    private final ApplicationContextRunner boot = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class));

    @Test
    void responsePayloadsAreByteIdenticalToJackson2() {
        boot.run(context -> {
            ObjectMapper jackson3 = context.getBean(ObjectMapper.class);
            for (Map<String, Object> payload : responsePayloads()) {
                assertThat(jackson3.writeValueAsString(payload))
                        .isEqualTo(JACKSON2_BOOT3_DEFAULTS.writeValueAsString(payload));
            }
        });
    }

    @Test
    void requestBodiesBindToMapOfStringsLikeJackson2() {
        List<String> bodies = List.of(
                "{\"query\":\"q\"}",
                "{\"query\":\"q\",\"enhanced\":\"true\"}",
                "{\"query\":\"q\",\"enhanced\":true}",
                "{\"query\":\"q\",\"enhanced\":false}",
                "{\"query\":\"q\",\"enhanced\":1}",
                "{\"query\":\"Unicode \\u00e9 \\\"quoted\\\" C:\\\\path\",\"extra\":\"ignored by the controller\"}",
                "{\"query\":null}");
        boot.run(context -> {
            ObjectMapper jackson3 = context.getBean(ObjectMapper.class);
            for (String body : bodies) {
                Map<String, String> viaJackson3 = jackson3.readValue(body, new TypeReference<Map<String, String>>() { });
                Map<String, String> viaJackson2 = JACKSON2_BOOT3_DEFAULTS.readValue(body,
                        new com.fasterxml.jackson.core.type.TypeReference<Map<String, String>>() { });
                assertThat(viaJackson3).as(body).isEqualTo(viaJackson2);
            }
        });
    }

    /** The shapes RagController returns, with the same map types and insertion order. */
    private static List<Map<String, Object>> responsePayloads() {
        Map<String, Object> basic = new HashMap<>();
        basic.put("query", "What is RAG? \"quoted\" <tag> & é ✓ \\ / \t");
        basic.put("response", "line 1\nline 2\u2028\u0001");
        basic.put("processingTimeMs", 1234567890123L);
        basic.put("service", "basic");

        Map<String, Object> enhanced = new HashMap<>(basic);
        enhanced.put("service", "enhanced");
        enhanced.put("features", Map.of("adjacentChunks", true, "contextOptimization", true, "deduplication", true));

        Map<String, Object> health = new HashMap<>();
        health.put("status", "UP");
        health.put("service", "RAG");
        health.put("chunkedMode", true);
        health.put("enhancedAvailable", false);

        Map<String, Object> error = new LinkedHashMap<>();
        error.put("error", "Failed to process query");
        error.put("message", null);

        return List.of(basic, enhanced, health, error,
                Map.of("error", "Query cannot be empty"),
                Map.of("error", "Failed to process enhanced query", "message", "boom"));
    }
}
