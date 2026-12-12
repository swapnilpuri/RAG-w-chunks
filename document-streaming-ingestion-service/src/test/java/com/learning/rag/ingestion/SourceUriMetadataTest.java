package com.learning.rag.ingestion;

import com.learning.rag.processor.StreamingDocumentProcessor;
import com.learning.rag.service.StreamingChunkingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SEC-007 (M1.4): stored document metadata carries the logical source URI {@code input/<file name>}, never the
 * host's absolute path (user names, folder structure).
 */
class SourceUriMetadataTest {

    @TempDir
    Path dir;

    @Test
    void storedMetadataHasARelativeSourceUriAndNoAbsolutePath() throws Exception {
        InMemoryIngestionStore store = new InMemoryIngestionStore();
        IngestionPipeline pipeline = new IngestionPipeline(store, new StreamingDocumentProcessor(),
                new StreamingChunkingService(), IngestionPipelineTest::unit, new JsonMapper(), 3);
        Path file = Files.writeString(dir.resolve("policy notes.md"), "# Policy\n\nRetention is seven years.\n");

        pipeline.ingest(file.toFile(), "policy notes.md", "md", "corr");

        String absolute = dir.toAbsolutePath().toString().replace("\\", "/");
        assertThat(store.metadataWritten).hasSize(2).allSatisfy(json -> {
            assertThat(json).contains("\"originalPath\":\"input/policy notes.md\"");
            assertThat(json).doesNotContain(absolute).doesNotContain(dir.getFileName().toString());
        });
    }
}
