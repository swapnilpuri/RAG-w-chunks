package com.learning.rag.ingestion;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.learning.rag.processor.StreamingDocumentProcessor;
import com.learning.rag.service.EmbeddingService;
import com.learning.rag.service.StreamingChunkingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * AC-FR-MDL-013 for ingestion: the packaged configuration keeps cloud embedding calls disabled; disabled, a file
 * fails with the retryable reason code PROVIDER_DISABLED, stages nothing and the embedding client is never
 * called; enabling needs the explicit property and writes an AUDIT entry. (The hermetic test configuration
 * enables the flag only so that Mockito doubles can stand in for the client.)
 */
class CloudEmbeddingGateTest {

    @TempDir
    Path dir;

    final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    final Logger configLogger = (Logger) LoggerFactory.getLogger(IngestionConfig.class);

    @BeforeEach
    void attach() {
        appender.start();
        configLogger.addAppender(appender);
    }

    @AfterEach
    void detach() {
        configLogger.detachAppender(appender);
    }

    @Test
    void thePackagedConfigurationDisablesCloudEmbedding() throws Exception {
        Properties packaged = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/application.properties")) {
            packaged.load(in);
        }
        assertThat(packaged.getProperty("rag.ingestion.provider.cloud-enabled")).isEqualTo("false");
    }

    @Test
    void disabledFilesFailRetryablyWithoutAnyProviderCall() throws Exception {
        EmbeddingService client = mock(EmbeddingService.class);
        TextEmbedder embedder = new IngestionConfig().textEmbedder(client, false);
        InMemoryIngestionStore store = new InMemoryIngestionStore();
        IngestionPipeline pipeline = new IngestionPipeline(store, new StreamingDocumentProcessor(),
                new StreamingChunkingService(), embedder, new JsonMapper(), 3);
        Path file = Files.writeString(dir.resolve("notes.md"), "# Notes\n\nSome text worth embedding.\n");

        assertThatThrownBy(() -> pipeline.ingest(file.toFile(), "notes.md", "md", "corr"))
                .isInstanceOfSatisfying(IngestionFailedException.class, e -> {
                    assertThat(e.failureClass()).isEqualTo(IngestionFailureClass.PROVIDER_DISABLED);
                    assertThat(e.failureClass().retryable()).isTrue();
                    assertThat(store.jobs.get(e.jobId()).status()).isEqualTo("FAILED");
                });
        assertThat(store.documents).isEmpty();
        verifyNoInteractions(client);
        assertThat(appender.list).noneMatch(event -> event.getFormattedMessage().startsWith("AUDIT"));
    }

    @Test
    void enablingRequiresTheFlagAndWritesAnAuditEntry() throws Exception {
        EmbeddingService client = mock(EmbeddingService.class);
        float[] vector = new float[]{1f};
        when(client.generateEmbedding("text")).thenReturn(vector);

        TextEmbedder embedder = new IngestionConfig().textEmbedder(client, true);

        assertThat(embedder.embed("text")).isSameAs(vector);
        verify(client).generateEmbedding("text");
        assertThat(appender.list).anySatisfy(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.WARN);
            assertThat(event.getFormattedMessage()).startsWith("AUDIT cloud-provider-usage ENABLED")
                    .contains("rag.ingestion.provider.cloud-enabled=true");
        });
    }
}
