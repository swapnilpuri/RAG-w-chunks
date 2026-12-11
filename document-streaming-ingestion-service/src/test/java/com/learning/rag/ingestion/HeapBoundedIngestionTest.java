package com.learning.rag.ingestion;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Heap-bounded ingestion of a 50 MB synthetic document (Batch 2B, PERF-002, AC-M1.3-06). A child JVM with
 * a 32 MB heap ingests the file through the real processor, canonicalizer and chunker; embeddings are a
 * fake (no provider) and the store keeps no rows. The negative control shows the limit is meaningful: the
 * same JVM settings cannot even hold the file as one string. The measured figures are written to
 * {@code target/heap-evidence/ingestion-50mb.txt}.
 */
class HeapBoundedIngestionTest {

    static final long FILE_BYTES = 50L * 1024 * 1024;
    static final String MAX_HEAP = "-Xmx32m";

    @TempDir
    Path dir;

    @Test
    void aFiftyMegabyteDocumentIsIngestedWithinA32MegabyteHeap() throws Exception {
        Path file = dir.resolve("synthetic-50mb.txt");
        writeSyntheticFile(file);
        assertThat(Files.size(file)).isGreaterThanOrEqualTo(FILE_BYTES);

        Run control = run("materialize", file);
        assertThat(control.exit).as("negative control output:%n%s", control.output).isNotZero();
        assertThat(control.output).contains("OutOfMemoryError");

        Run probe = run("ingest", file);
        assertThat(probe.exit).as("probe output:%n%s", probe.output).isZero();
        Matcher m = Pattern.compile("RESULT status=(\\w+) chunks=(\\d+) storedChunks=(\\d+) embedCalls=(\\d+) fileBytes=(\\d+) "
                + "maxHeapBytes=(\\d+) sampledPeakHeapBytes=(\\d+) heapPoolPeakSumBytes=(\\d+) millis=(\\d+)").matcher(probe.output);
        assertThat(m.find()).as(probe.output).isTrue();
        long chunks = Long.parseLong(m.group(2));
        assertThat(m.group(1)).isEqualTo("SUCCEEDED");
        assertThat(chunks).isGreaterThan(FILE_BYTES / 1000);
        assertThat(Long.parseLong(m.group(3))).isEqualTo(chunks);
        assertThat(Long.parseLong(m.group(4))).isEqualTo(chunks);
        long maxHeap = Long.parseLong(m.group(6));
        assertThat(maxHeap).isLessThanOrEqualTo(40L * 1024 * 1024);
        assertThat(Long.parseLong(m.group(7))).isLessThan(maxHeap);

        Path evidence = Path.of("target", "heap-evidence");
        Files.createDirectories(evidence);
        Files.writeString(evidence.resolve("ingestion-50mb.txt"), "jvm=" + MAX_HEAP + " -XX:+UseSerialGC\n"
                + "java.version=" + System.getProperty("java.version") + "\n"
                + "negativeControl.exit=" + control.exit + " (OutOfMemoryError when the file is held as one string)\n"
                + m.group(0) + "\n", StandardCharsets.UTF_8);
        System.out.println("[heap-evidence] " + m.group(0));
    }

    record Run(int exit, String output) {
    }

    private Run run(String mode, Path file) throws IOException, InterruptedException {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        List<String> command = new ArrayList<>(List.of(java, MAX_HEAP, "-XX:+UseSerialGC",
                "-cp", System.getProperty("java.class.path"), HeapProbe.class.getName(), mode, file.toString()));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        byte[] output = process.getInputStream().readAllBytes();
        assertThat(process.waitFor(5, TimeUnit.MINUTES)).isTrue();
        return new Run(process.exitValue(), new String(output, StandardCharsets.UTF_8));
    }

    private static void writeSyntheticFile(Path file) throws IOException {
        String[] words = {"ledger", "payment", "gateway", "reconciliation", "settlement", "risk", "portfolio",
            "onboarding", "loyalty", "analytics", "exposure", "limit", "audit", "control", "batch"};
        long written = 0;
        long n = 0;
        try (BufferedWriter out = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            StringBuilder sentence = new StringBuilder(256);
            while (written < FILE_BYTES) {
                sentence.setLength(0);
                sentence.append("Record ").append(n).append(':');
                for (int i = 0; i < 12; i++) {
                    sentence.append(' ').append(words[(int) ((n * 7 + i * 3) % words.length)]);
                }
                sentence.append(n % 9 == 8 ? ".\n\n" : ". ");
                out.append(sentence);
                written += sentence.length();
                n++;
            }
        }
    }
}
