package com.learning.rag.isolation;

import com.learning.rag.service.StreamingIngestionService;
import com.learning.rag.support.HermeticSpringBootTest;
import org.apache.camel.CamelContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.util.FileSystemUtils;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

/**
 * Positive control for {@link CamelFilePollingIsolationTest}: when polling is explicitly enabled, the
 * same route definition does consume a file from a temporary input folder. This shows that the
 * sentinel check would detect polling, and that normal ingestion behaviour outside the test
 * configuration is preserved. Only temporary folders and a mocked ingestion service are used.
 */
@HermeticSpringBootTest
@MockitoBean(types = StreamingIngestionService.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CamelFilePollingPositiveControlTest {

    private static final Path ROOT = createTempRoot();
    private static final Path INPUT = ROOT.resolve("input");
    private static final Path ARCHIVE = ROOT.resolve("archive");
    private static final Path FAILURE = ROOT.resolve("failure");

    @DynamicPropertySource
    static void enabledPollingOnTemporaryFolders(DynamicPropertyRegistry registry) {
        registry.add("document.polling.enabled", () -> "true");
        registry.add("document.input.path", INPUT::toString);
        registry.add("document.archive.path", ARCHIVE::toString);
        registry.add("document.failure.path", FAILURE::toString);
        registry.add("document.poll-interval", () -> "100");
        registry.add("document.poll-initial-delay", () -> "0");
    }

    @Autowired
    private CamelContext camelContext;

    @Autowired
    private StreamingIngestionService ingestionService;

    @AfterAll
    static void cleanUp() throws IOException {
        FileSystemUtils.deleteRecursively(ROOT);
    }

    @Test
    void enabledPollingConsumesAFileFromTheConfiguredFolder() throws Exception {
        assertThat(camelContext.getRoute("document-file-polling")).isNotNull();

        Files.createDirectories(INPUT);
        Path control = INPUT.resolve("control.txt");
        Files.writeString(control, "positive control");

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                verify(ingestionService).ingestDocumentStreaming(any(File.class), eq("control.txt"), eq("txt")));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(ARCHIVE.resolve("control.txt")).exists());
        assertThat(control).doesNotExist();
    }

    private static Path createTempRoot() {
        try {
            return Files.createTempDirectory("hermetic-camel-control-");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
