package com.learning.rag.processor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StreamingDocumentProcessorTest {

    private final StreamingDocumentProcessor processor = new StreamingDocumentProcessor();

    @TempDir
    Path tempDir;

    @Test
    void getDocumentReader_readsMarkdownFilesAsUtf8Text() throws Exception {
        Path markdown = tempDir.resolve("synthetic-app.md");
        Files.writeString(markdown, "# Synthetic App\n\nSupports UPI and net banking.", StandardCharsets.UTF_8);

        String extracted = readAll(processor.getDocumentReader(markdown.toFile(), "md"));

        assertTrue(extracted.contains("# Synthetic App"));
        assertTrue(extracted.contains("UPI and net banking"));
    }

    @Test
    void getDocumentReader_acceptsMarkdownExtensionAlias() throws Exception {
        Path markdown = tempDir.resolve("synthetic-app.markdown");
        Files.writeString(markdown, "# Synthetic App\n\nAlias extension works.", StandardCharsets.UTF_8);

        String extracted = readAll(processor.getDocumentReader(markdown.toFile(), "markdown"));

        assertTrue(extracted.contains("Alias extension works."));
    }

    @Test
    void getDocumentReader_stillReadsTxtFiles() throws Exception {
        Path text = tempDir.resolve("notes.txt");
        Files.writeString(text, "Plain text still works.", StandardCharsets.UTF_8);

        String extracted = readAll(processor.getDocumentReader(text.toFile(), "txt"));

        assertEquals("Plain text still works.", extracted);
    }

    private String readAll(Reader reader) throws Exception {
        try (reader) {
            StringBuilder sb = new StringBuilder();
            char[] buffer = new char[128];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                sb.append(buffer, 0, read);
            }
            return sb.toString();
        }
    }
}