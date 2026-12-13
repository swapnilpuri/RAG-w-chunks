package com.rag.learning.demorag.compat;

import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagResponse;
import com.rag.learning.demorag.api.RagSource;
import org.junit.jupiter.api.Test;

import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * docs/api/rag-v1.openapi.yaml documents every response field, every source field and every error code
 * with its HTTP status (Batch 2B, DEF-019, AC-M1.3-01, AC-M1.3-06). A textual check: no YAML or OpenAPI
 * library is added.
 */
class OpenApiDocumentTest {

    static String document() throws Exception {
        Path path = Path.of(System.getProperty("hermetic.module.basedir", "."), "..", "docs", "api", "rag-v1.openapi.yaml")
                .normalize();
        assertThat(path).exists();
        return Files.readString(path);
    }

    @Test
    void everyResponseAndSourceFieldIsDocumented() throws Exception {
        String yaml = document();
        for (Class<?> type : new Class<?>[] {RagResponse.class, RagSource.class,
                com.rag.learning.demorag.api.RagRetrieveResponse.class, com.rag.learning.demorag.api.RagEvidence.class,
                com.rag.learning.demorag.api.RagCitation.class}) {
            for (RecordComponent component : type.getRecordComponents()) {
                assertThat(yaml).as(type.getSimpleName() + "." + component.getName())
                        .containsPattern("(?m)^\\s+" + component.getName() + ":");
            }
        }
    }

    @Test
    void everyErrorCodeIsDocumentedWithItsStatus() throws Exception {
        String yaml = document();
        for (RagErrorCode code : RagErrorCode.values()) {
            assertThat(yaml).contains(code.name() + " " + code.status().value());
        }
        assertThat(yaml).contains("/api/rag/v1/ask:", "/api/rag/v1/ask-enhanced:", "/api/rag/v1/health:",
                "/api/rag/v1/retrieve:", "/api/rag/v1/citations/{chunkId}:", "/api/rag/v1/traces:", "/api/rag/v1/ask/stream:",
                "/api/rag/v1/admin/audit:");
    }
}
