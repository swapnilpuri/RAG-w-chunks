package com.learning.rag.ingestion;

import com.learning.rag.processor.StreamingDocumentProcessor;
import com.learning.rag.service.StreamingChunkingService;
import com.learning.rag.service.StreamingIngestionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * AC-FR-OBS-012 (SEC-003) for ingestion: ingesting a document, and failing one because the embedding provider
 * answered with an error that echoes the chunk text, leaves no document content in the log output (file names,
 * job ids, counts and reason codes only). The test logs at the logging system's default level, which is at
 * least as verbose as the packaged profile (com.learning.rag=INFO). A positive control shows the ingestion was
 * logged.
 */
@ExtendWith(OutputCaptureExtension.class)
class IngestionLogRedactionTest {

    static final String SECRET = "CONTENT-MARKER-3b8d the settlement account is 12345678";

    @TempDir
    Path dir;

    StreamingIngestionService service(TextEmbedder embedder) {
        IngestionPipeline pipeline = new IngestionPipeline(new InMemoryIngestionStore(),
                new StreamingDocumentProcessor(), new StreamingChunkingService(), embedder, new JsonMapper(), 3);
        return new StreamingIngestionService(pipeline, new StaticListableBeanFactory().getBeanProvider(
                io.micrometer.core.instrument.MeterRegistry.class));
    }

    @Test
    void documentContentIsNeverLogged(CapturedOutput output) throws Exception {
        Path ok = Files.writeString(dir.resolve("ledger.md"), "# Ledger\n\n" + SECRET + "\n");
        IngestionResult result = service(IngestionPipelineTest::unit).ingestDocumentStreaming(ok.toFile(), "ledger.md", "md");
        assertThat(result.status()).isEqualTo(IngestionResult.Status.SUCCEEDED);

        Path failing = Files.writeString(dir.resolve("ledger-2.md"), "# Ledger 2\n\n" + SECRET + " again\n");
        assertThatThrownBy(() -> service(text -> {
            throw new java.io.IOException("provider rejected input: " + text);
        }).ingestDocumentStreaming(failing.toFile(), "ledger-2.md", "md"))
                .isInstanceOfSatisfying(IngestionFailedException.class,
                        e -> assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.EMBEDDING_FAILURE));

        String logs = output.getAll();
        assertThat(logs).as("positive control: the ingestions were logged")
                .contains("Ingested ledger.md", "Ingestion of ledger-2.md failed", "EMBEDDING_FAILURE");
        assertThat(logs).doesNotContain("CONTENT-MARKER-3b8d", "settlement account", "12345678");
    }
}
