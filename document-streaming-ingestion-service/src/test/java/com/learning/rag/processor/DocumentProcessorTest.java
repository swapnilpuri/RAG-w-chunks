package com.learning.rag.processor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

class DocumentProcessorTest {

    private final DocumentProcessor processor = new DocumentProcessor();

    @TempDir
    Path tempDir;

    @Test
    void extractText_readsMarkdownAsUtf8Text() throws Exception {
        Path markdown = tempDir.resolve("architecture-decisions.md");
        Files.writeString(markdown, "# ADR\n\nUse pgvector for vector storage.", StandardCharsets.UTF_8);

        String extracted = processor.extractText(markdown.toFile(), "md");

        assertTrue(extracted.contains("Use pgvector"));
    }

    @Test
    void extractText_readsMarkdownAliasAsUtf8Text() throws Exception {
        Path markdown = tempDir.resolve("architecture-decisions.markdown");
        Files.writeString(markdown, "# ADR\n\nChunk-level retrieval improves precision.", StandardCharsets.UTF_8);

        String extracted = processor.extractText(markdown.toFile(), "markdown");

        assertTrue(extracted.contains("Chunk-level retrieval"));
    }
}