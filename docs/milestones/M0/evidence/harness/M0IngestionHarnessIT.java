package com.learning.rag.m0;

import com.learning.rag.service.EmbeddingService;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * M0 scratch-only runtime harness (NOT part of the repository).
 * Runs the real Camel route + StreamingIngestionService + JPA against a
 * DISPOSABLE pgvector container. The Gemini EmbeddingService is replaced by
 * a deterministic mock, so no provider call can occur.
 */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:postgresql://127.0.0.1:55432/rag_db",
    "spring.datasource.username=rag_user",
    "spring.datasource.password=m0_disposable",
    "spring.jpa.show-sql=false",
    "document.poll-interval=500",
    "embedding.gemini.api-key=m0-placeholder-never-used"
})
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class M0IngestionHarnessIT {

    static final Path ROOT = Path.of(System.getProperty("m0.harnessRoot"));
    static final Path INPUT = ROOT.resolve("input");
    static final Path ARCHIVE = ROOT.resolve("archive");
    static final Path FAILURE = ROOT.resolve("failure");
    static final AtomicInteger CALLS = new AtomicInteger();

    static {
        System.setProperty("document.input.path", INPUT.toString());
        System.setProperty("document.archive.path", ARCHIVE.toString());
        System.setProperty("document.failure.path", FAILURE.toString());
    }

    @MockitoBean
    EmbeddingService embeddingService;

    @Autowired
    JdbcTemplate jdbc;

    static float[] unitVector(String text) {
        java.util.Random r = new java.util.Random(text.hashCode());
        float[] v = new float[3072];
        double n = 0;
        for (int i = 0; i < v.length; i++) { v[i] = (float) r.nextGaussian(); n += v[i] * v[i]; }
        n = Math.sqrt(n);
        for (int i = 0; i < v.length; i++) v[i] /= (float) n;
        return v;
    }

    void stubEmbeddings(String failOnTextContaining) throws IOException {
        when(embeddingService.generateEmbedding(anyString())).thenAnswer(inv -> {
            String t = inv.getArgument(0);
            CALLS.incrementAndGet();
            if (failOnTextContaining != null && t.contains(failOnTextContaining)) {
                throw new IOException("M0 simulated embedding provider failure");
            }
            return unitVector(t);
        });
    }

    static void waitFor(Path p, long ms) throws InterruptedException {
        long end = System.currentTimeMillis() + ms;
        while (!Files.exists(p) && System.currentTimeMillis() < end) Thread.sleep(200);
        Thread.sleep(1500);
    }

    static String tree(Path p) throws IOException {
        if (!Files.exists(p)) return "(missing)";
        try (Stream<Path> s = Files.walk(p)) {
            return s.filter(Files::isRegularFile).map(x -> ROOT.relativize(x).toString().replace('\\', '/')).sorted().toList().toString();
        }
    }

    void dump(String label) throws IOException {
        List<Map<String, Object>> docs = jdbc.queryForList(
            "select id, filename, file_type, total_chunks, metadata::text md from document_master order by ingested_at");
        System.out.println("M0HARNESS|" + label + "|document_master=" + docs);
        System.out.println("M0HARNESS|" + label + "|chunks=" + jdbc.queryForList(
            "select dm.filename, count(dc.id) n, min(dc.chunk_index) mn, max(dc.chunk_index) mx, count(dc.embedding) withEmb " +
            "from document_master dm left join document_chunks dc on dc.document_id=dm.id group by dm.filename"));
        System.out.println("M0HARNESS|" + label + "|files input=" + tree(INPUT) + " archive=" + tree(ARCHIVE) + " failure=" + tree(FAILURE));
        System.out.println("M0HARNESS|" + label + "|embeddingCalls=" + CALLS.get());
    }

    @Test @Order(1)
    void ingestSyntheticMarkdown() throws Exception {
        stubEmbeddings(null);
        Path src = Path.of(System.getProperty("m0.syntheticDocs")).resolve("incident-reports.md");
        Files.createDirectories(INPUT);
        Files.copy(src, INPUT.resolve("incident-reports.md"));
        waitFor(ARCHIVE.resolve("incident-reports.md"), 30000);
        dump("after-success");
        List<Map<String, Object>> rows = jdbc.queryForList(
            "select dc.id, dc.chunk_index, length(dc.content) len, dc.token_count, vector_dims(dc.embedding) dims " +
            "from document_chunks dc order by chunk_index");
        System.out.println("M0HARNESS|chunkRows=" + rows);
        List<String> contents = jdbc.queryForList("select content from document_chunks order by chunk_index", String.class);
        for (int i = 0; i + 1 < contents.size(); i++) {
            System.out.println("M0HARNESS|storedOverlap " + i + "->" + (i + 1) + " = " + M0ChunkingProbeTest.overlap(contents.get(i), contents.get(i + 1)));
        }
        System.out.println("M0HARNESS|idLooksLikeUuid=" + jdbc.queryForList("select id ~ '^[0-9a-f-]{36}$' ok from document_master", Boolean.class));
    }

    @Test @Order(2)
    void duplicateFilenameIsRejected() throws Exception {
        stubEmbeddings(null);
        int before = CALLS.get();
        Files.writeString(INPUT.resolve("incident-reports.md"), "# Changed content\n\nA new version of the same file.", StandardCharsets.UTF_8);
        waitFor(FAILURE.resolve("incident-reports.md"), 30000);
        dump("after-duplicate");
        System.out.println("M0HARNESS|duplicate embeddingCallsDuringDuplicate=" + (CALLS.get() - before));
    }

    @Test @Order(3)
    void midDocumentEmbeddingFailure() throws Exception {
        stubEmbeddings("FAILMARKER");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 60; i++) sb.append("Paragraph ").append(i).append(" describes the payment flow in detail. ");
        sb.append("FAILMARKER appears here. ");
        for (int i = 0; i < 60; i++) sb.append("Trailing paragraph ").append(i).append(" adds context. ");
        Files.writeString(INPUT.resolve("partial-failure.md"), sb.toString(), StandardCharsets.UTF_8);
        waitFor(FAILURE.resolve("partial-failure.md"), 30000);
        dump("after-mid-failure");
    }

    @Test @Order(4)
    void corruptPdf() throws Exception {
        stubEmbeddings(null);
        Files.writeString(INPUT.resolve("corrupt.pdf"), "this is not a pdf", StandardCharsets.UTF_8);
        waitFor(FAILURE.resolve("corrupt.pdf"), 30000);
        dump("after-corrupt-pdf");
    }

    @Test @Order(5)
    void emptyFile() throws Exception {
        stubEmbeddings(null);
        Files.writeString(INPUT.resolve("empty.txt"), "   ", StandardCharsets.UTF_8);
        waitFor(ARCHIVE.resolve("empty.txt"), 15000);
        waitFor(FAILURE.resolve("empty.txt"), 5000);
        dump("after-empty");
    }
}
