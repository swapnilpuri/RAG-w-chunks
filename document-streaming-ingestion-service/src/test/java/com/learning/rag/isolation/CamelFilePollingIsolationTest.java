package com.learning.rag.isolation;

import com.learning.rag.service.StreamingIngestionService;
import com.learning.rag.support.HermeticSpringBootTest;
import org.apache.camel.CamelContext;
import org.apache.camel.Route;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * TEST-003: with the hermetic test configuration the {@code document-file-polling} route is never
 * registered, so no file consumer exists. A sentinel file in a temporary input folder stays untouched
 * for longer than the positive control ({@link CamelFilePollingPositiveControlTest}) needs to consume
 * the same kind of file with polling enabled and the same timings.
 */
@HermeticSpringBootTest
@MockitoBean(types = StreamingIngestionService.class)
class CamelFilePollingIsolationTest {

    private static final Path ROOT = createTempRoot();
    private static final Path INPUT = ROOT.resolve("input");
    private static final Path ARCHIVE = ROOT.resolve("archive");
    private static final Path FAILURE = ROOT.resolve("failure");

    @DynamicPropertySource
    static void temporaryFolders(DynamicPropertyRegistry registry) {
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
    void filePollingRouteAndFileConsumerAreNotRegistered() {
        assertThat(camelContext.getRoute("document-file-polling")).isNull();
        assertThat(camelContext.getRoutes()).extracting(Route::getRouteId)
                .containsExactlyInAnyOrder("document-ingestion-route", "ingestion-success-handler",
                        "ingestion-error-handler");
        assertThat(camelContext.getRoutes())
                .allSatisfy(route -> assertThat(route.getEndpoint().getEndpointUri()).startsWith("direct:"));
        assertThat(camelContext.getEndpoints())
                .noneSatisfy(endpoint -> assertThat(endpoint.getEndpointUri()).startsWith("file:"));
    }

    @Test
    void sentinelInputFileIsNeverConsumed() throws Exception {
        Files.createDirectories(INPUT);
        Path sentinel = INPUT.resolve("sentinel.txt");
        byte[] content = "hermetic sentinel - must not be ingested".getBytes(StandardCharsets.UTF_8);
        Files.write(sentinel, content);
        FileTime fixed = FileTime.from(Instant.parse("2026-01-01T00:00:00Z"));
        Files.setLastModifiedTime(sentinel, fixed);

        // Supplementary evidence only; the primary evidence is the absent route above. The positive
        // control consumes such a file within about 5 s (readLockCheckInterval) with these timings.
        Thread.sleep(8_000);

        assertThat(sentinel).exists();
        assertThat(Files.readAllBytes(sentinel)).isEqualTo(content);
        assertThat(Files.getLastModifiedTime(sentinel)).isEqualTo(fixed);
        try (var entries = Files.list(INPUT)) {
            assertThat(entries).containsExactly(sentinel);
        }
        assertThat(ARCHIVE).doesNotExist();
        assertThat(FAILURE).doesNotExist();
        verifyNoInteractions(ingestionService);
    }

    private static Path createTempRoot() {
        try {
            return Files.createTempDirectory("hermetic-camel-isolation-");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
