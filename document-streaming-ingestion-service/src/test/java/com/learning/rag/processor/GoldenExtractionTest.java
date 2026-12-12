package com.learning.rag.processor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Golden-file extraction tests (AC-FR-KB-005; gap closed in M1.4). Every committed input under
 * {@code golden/inputs/} is extracted through the real processor and canonicalizer and must equal its
 * committed {@code golden/expected/<input>.txt} exactly. There are at least two fixtures per supported format,
 * the PDF, DOCX and XLSX inputs were written by PDFBox and POI themselves ({@link GoldenFixtureGenerator}), and
 * no extracted text starts with U+FEFF, also when a text input itself starts with a byte-order mark.
 */
class GoldenExtractionTest {

    static final List<String> FORMATS = List.of("txt", "md", "pdf", "docx", "xlsx");

    @TempDir
    Path dir;

    final StreamingDocumentProcessor processor = new StreamingDocumentProcessor();

    static Path golden() throws URISyntaxException {
        return Path.of(GoldenExtractionTest.class.getResource("/golden").toURI());
    }

    static List<Path> inputs() throws Exception {
        try (Stream<Path> files = Files.list(golden().resolve("inputs"))) {
            return files.sorted().toList();
        }
    }

    static String type(Path file) {
        String name = file.getFileName().toString();
        return name.substring(name.lastIndexOf('.') + 1);
    }

    @Test
    void atLeastTwoGoldenFixturesPerSupportedFormat() throws Exception {
        Map<String, Long> perFormat = inputs().stream()
                .collect(Collectors.groupingBy(GoldenExtractionTest::type, TreeMap::new, Collectors.counting()));
        for (String format : FORMATS) {
            assertThat(perFormat.getOrDefault(format, 0L)).as(format).isGreaterThanOrEqualTo(2);
        }
        try (Stream<Path> expected = Files.list(golden().resolve("expected"))) {
            assertThat(expected.count()).isEqualTo(inputs().size());
        }
    }

    @Test
    void everyGoldenInputExtractsExactlyToItsExpectedText() throws Exception {
        for (Path input : inputs()) {
            Path expectedFile = golden().resolve("expected").resolve(input.getFileName() + ".txt");
            assertThat(expectedFile).as("expected output of " + input.getFileName()).exists();
            String expected = Files.readString(expectedFile, StandardCharsets.UTF_8);
            String actual = GoldenFixtureGenerator.extract(processor, input);
            assertThat(actual).as(input.getFileName().toString()).isEqualTo(expected);
            assertThat(actual).as(input.getFileName().toString()).isNotEmpty().doesNotStartWith("﻿");
        }
    }

    @Test
    void aTextInputWithAByteOrderMarkExtractsLikeTheSameInputWithout() throws Exception {
        for (Path input : inputs()) {
            String type = type(input);
            if (!type.equals("txt") && !type.equals("md")) {
                continue;
            }
            byte[] bytes = Files.readAllBytes(input);
            byte[] withBom = new byte[bytes.length + 3];
            withBom[0] = (byte) 0xEF;
            withBom[1] = (byte) 0xBB;
            withBom[2] = (byte) 0xBF;
            System.arraycopy(bytes, 0, withBom, 3, bytes.length);
            Path copy = Files.write(dir.resolve("bom-" + input.getFileName()), withBom);
            String actual = GoldenFixtureGenerator.extract(processor, copy);
            assertThat(actual).doesNotStartWith("﻿")
                    .isEqualTo(Files.readString(golden().resolve("expected").resolve(input.getFileName() + ".txt")));
        }
    }
}
