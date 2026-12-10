package com.learning.rag.compat;

import com.learning.rag.service.StreamingIngestionService;
import com.learning.rag.support.HermeticSpringBootTest;
import org.apache.camel.CamelContext;
import org.apache.camel.Route;
import org.apache.camel.component.file.FileEndpoint;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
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
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * SEC-004a (CP-2A-03): the ingestion routes behave the same on Camel 4.22.3 / Spring Boot 4 as on
 * Camel 4.2.0 / Spring Boot 3.5: route ids, the file consumer options as Camel resolves them, the include
 * filter, the success path (archive copy) and the exception path (handled, failure-folder copy), and the
 * exact files left on disk, including the {@code inprogress} pre-move and the default {@code .camel} move.
 * The expected end states were recorded by running this same test against the accepted baseline
 * (e7a1e08, Camel 4.2.0). Corrective lifecycle work (DEF-011, AC-M1.2-05) is Batch 2B scope and is not
 * introduced here. Temporary folders and a mocked ingestion service only.
 */
@HermeticSpringBootTest
@MockitoBean(types = StreamingIngestionService.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class CamelRouteCompatibilityTest {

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
    @Order(1)
    void routesAndFileConsumerOptionsAreUnchanged() {
        assertThat(camelContext.getRoutes()).extracting(Route::getRouteId).containsExactlyInAnyOrder(
                "document-ingestion-route", "ingestion-success-handler", "ingestion-error-handler",
                "document-file-polling");
        FileEndpoint endpoint = (FileEndpoint) camelContext.getRoute("document-file-polling").getEndpoint();
        assertThat(endpoint.isNoop()).isFalse();
        assertThat(endpoint.isDelete()).isFalse();
        assertThat(endpoint.getReadLock()).isEqualTo("changed");
        assertThat(endpoint.getReadLockCheckInterval()).isEqualTo(5000L);
        assertThat(endpoint.getPreMove()).hasToString("${file:parent}/inprogress/${file:onlyname}");
        assertThat(endpoint.getMove()).as("default move (.camel) as before").isNull();
        assertThat(endpoint.getInclude())
                .isEqualTo(".*\\.(pdf|PDF|xlsx|XLSX|docx|DOCX|txt|TXT|md|MD|markdown|MARKDOWN)");
        assertThat(endpoint.getDelay()).isEqualTo(100L);
        assertThat(endpoint.getInitialDelay()).isEqualTo(0L);
    }

    @Test
    @Order(2)
    void successAndFailurePathsLeaveTheSameFilesAsTheBaseline() throws Exception {
        doThrow(new IllegalStateException("synthetic ingestion failure"))
                .when(ingestionService).ingestDocumentStreaming(any(File.class), eq("broken.md"), eq("md"));
        Files.createDirectories(INPUT);
        Files.writeString(INPUT.resolve("ignored.csv"), "not an included type");
        Files.writeString(INPUT.resolve("good.txt"), "success path");
        Files.writeString(INPUT.resolve("broken.md"), "failure path");

        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> {
            assertThat(ARCHIVE.resolve("good.txt")).exists();
            assertThat(FAILURE.resolve("broken.md")).exists();
        });
        verify(ingestionService).ingestDocumentStreaming(any(File.class), eq("good.txt"), eq("txt"));
        verify(ingestionService).ingestDocumentStreaming(any(File.class), eq("broken.md"), eq("md"));
        verify(ingestionService, never()).ingestDocumentStreaming(any(File.class), eq("ignored.csv"), any());

        // Let the consumer finish its post-processing (commit/rollback moves) before reading the end state.
        await().pollDelay(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(filesUnder(ROOT)).isEqualTo(EXPECTED_END_STATE));
        assertThat(Files.readString(ARCHIVE.resolve("good.txt"))).isEqualTo("success path");
        assertThat(Files.readString(FAILURE.resolve("broken.md"))).isEqualTo("failure path");
    }

    /** Recorded on the accepted baseline (Camel 4.2.0); see the class comment. */
    private static final List<String> EXPECTED_END_STATE = List.of(
            "archive/good.txt",
            "failure/broken.md",
            "input/ignored.csv",
            "input/inprogress/.camel/broken.md",
            "input/inprogress/.camel/good.txt");

    private static List<String> filesUnder(Path root) throws IOException {
        try (Stream<Path> paths = Files.walk(root)) {
            List<String> files = paths.filter(Files::isRegularFile)
                    .map(p -> root.relativize(p).toString().replace(File.separatorChar, '/'))
                    .sorted().toList();
            return files;
        }
    }

    private static Path createTempRoot() {
        try {
            return Files.createTempDirectory("hermetic-camel-compat-");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
