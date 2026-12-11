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
 * The file route contract on Camel 4.22.3 / Spring Boot 4.
 *
 * <p>SEC-004a (CP-2A-03) recorded the baseline end state here, including the DEF-011 defect: every input
 * file was <em>copied</em> to the archive or failure folder and a second copy stayed behind in
 * {@code input/inprogress/.camel/}. Batch 2B (DEF-011, AC-M1.2-05) corrects the lifecycle, and this test
 * now pins the corrected contract (superseded assertions are listed in
 * docs/milestones/M1.2/SUPERSEDED_TEST_ASSERTIONS.md): the route ids, include filter, pre-move,
 * {@code changed} read lock (5000 ms) and poll settings are unchanged; on completion the file is
 * <em>moved</em> (not copied) to exactly one place, {@code archive/<name>} or {@code failure/<name>}, a
 * taken name gets a numbered name instead of being overwritten, and nothing is left under {@code input/}
 * (no {@code inprogress} or {@code .camel} copies). Temporary folders and a mocked ingestion service only.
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
        assertThat(endpoint.getMove()).as("one decided move, no default .camel copy")
                .hasToString("header(RagFinalPath)");
        assertThat(endpoint.getMoveFailed()).as("unhandled failures still leave exactly one file").isNotNull();
        assertThat(endpoint.getMoveFailed().toString()).contains("unhandled");
        assertThat(endpoint.getInclude())
                .isEqualTo(".*\\.(pdf|PDF|xlsx|XLSX|docx|DOCX|txt|TXT|md|MD|markdown|MARKDOWN)");
        assertThat(endpoint.getDelay()).isEqualTo(100L);
        assertThat(endpoint.getInitialDelay()).isEqualTo(0L);
    }

    @Test
    @Order(2)
    void eachInputFileIsMovedToExactlyOneArchiveOrFailureFile() throws Exception {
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

    @Test
    @Order(3)
    void manyInputsGiveExactlyOneOutputEachAndNeverOverwrite() throws Exception {
        doThrow(new IllegalStateException("synthetic ingestion failure"))
                .when(ingestionService).ingestDocumentStreaming(any(File.class), eq("bad-1.txt"), eq("txt"));
        doThrow(new IllegalStateException("synthetic ingestion failure"))
                .when(ingestionService).ingestDocumentStreaming(any(File.class), eq("broken.md"), eq("md"));
        // Reused names: good.txt and broken.md already exist in archive/ and failure/ from the previous test.
        Files.writeString(INPUT.resolve("good.txt"), "second good");
        Files.writeString(INPUT.resolve("broken.md"), "second broken");
        for (int i = 1; i <= 4; i++) {
            Files.writeString(INPUT.resolve("ok-" + i + ".md"), "ok " + i);
        }
        Files.writeString(INPUT.resolve("bad-1.txt"), "bad");

        List<String> expected = List.of(
                "archive/good-1.txt", "archive/good.txt",
                "archive/ok-1.md", "archive/ok-2.md", "archive/ok-3.md", "archive/ok-4.md",
                "failure/bad-1.txt", "failure/broken-1.md", "failure/broken.md",
                "input/ignored.csv");
        await().atMost(Duration.ofSeconds(90)).pollDelay(Duration.ofSeconds(1))
                .untilAsserted(() -> assertThat(filesUnder(ROOT)).isEqualTo(expected));
        assertThat(Files.readString(ARCHIVE.resolve("good.txt"))).isEqualTo("success path");
        assertThat(Files.readString(ARCHIVE.resolve("good-1.txt"))).isEqualTo("second good");
        assertThat(Files.readString(FAILURE.resolve("broken-1.md"))).isEqualTo("second broken");
    }

    /** The corrected end state (DEF-011): one moved file per input, nothing left under input/ but the ignored file. */
    private static final List<String> EXPECTED_END_STATE = List.of(
            "archive/good.txt",
            "failure/broken.md",
            "input/ignored.csv");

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
