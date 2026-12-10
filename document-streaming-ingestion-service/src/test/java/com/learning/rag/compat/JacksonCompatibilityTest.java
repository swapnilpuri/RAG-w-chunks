package com.learning.rag.compat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.ObjectMapper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SEC-004a (CP-2A-03): IngestionService and StreamingIngestionService now use the Jackson 3 mapper that
 * Spring Boot 4 auto-configures instead of a Jackson 2 bean. The document and chunk metadata JSON they store
 * must stay byte-identical, including the read-modify-write in
 * {@code StreamingIngestionService.updateDocumentMetadata}, so existing and new rows look the same.
 */
class JacksonCompatibilityTest {

    private static final com.fasterxml.jackson.databind.ObjectMapper JACKSON2 =
            new com.fasterxml.jackson.databind.ObjectMapper();

    private final ApplicationContextRunner boot = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class));

    @Test
    void documentAndChunkMetadataAreByteIdenticalToJackson2() {
        boot.run(context -> {
            ObjectMapper jackson3 = context.getBean(ObjectMapper.class);
            for (Map<String, Object> metadata : metadataShapes()) {
                assertThat(jackson3.writeValueAsString(metadata))
                        .isEqualTo(JACKSON2.writeValueAsString(metadata));
            }
        });
    }

    @Test
    @SuppressWarnings("unchecked")
    void metadataUpdateReadModifyWriteIsByteIdenticalToJackson2() {
        String stored = "{\"fileSize\":3000000000,\"originalPath\":\"C:/data/in/a \\\"b\\\".docx\",\"ratio\":0.1}";
        boot.run(context -> {
            ObjectMapper jackson3 = context.getBean(ObjectMapper.class);
            Map<String, Object> viaJackson3 = jackson3.readValue(stored, Map.class);
            Map<String, Object> viaJackson2 = JACKSON2.readValue(stored, Map.class);
            assertThat(viaJackson3).isEqualTo(viaJackson2);
            assertThat(viaJackson3.get("fileSize")).isInstanceOf(Long.class);
            for (Map<String, Object> metadata : List.of(viaJackson3, viaJackson2)) {
                metadata.put("totalChunks", 42);
                metadata.put("contentLength", 123456);
            }
            assertThat(jackson3.writeValueAsString(viaJackson3)).isEqualTo(JACKSON2.writeValueAsString(viaJackson2));
        });
    }

    /** The shapes the ingestion services build (HashMap, same keys and value types). */
    private static List<Map<String, Object>> metadataShapes() {
        Map<String, Object> document = new HashMap<>();
        document.put("fileSize", 5_000_000_000L);
        document.put("originalPath", "C:\\Users\\x\\in\\Résumé \"final\".pdf".replace("\\", "/"));
        document.put("contentLength", 52_428_800);
        document.put("totalChunks", 0);

        Map<String, Object> chunk = new HashMap<>();
        chunk.put("characterCount", 1000);
        chunk.put("estimatedTokens", 250);

        Map<String, Object> streamingDocument = new HashMap<>();
        streamingDocument.put("fileSize", 0L);
        streamingDocument.put("originalPath", "/work/input/emoji-\uD83D\uDE00-\u2028.md");
        return List.of(document, chunk, streamingDocument);
    }
}
