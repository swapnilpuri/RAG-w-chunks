package com.learning.rag.processor;

import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.FileInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    // ---- DEF-012: DOCX resource management ----

    @Test
    void docx_validContentIsReadableThroughReturnedReader() throws Exception {
        Path docx = writeDocx("valid.docx", "Synthetic DOCX paragraph about UPI payments.");

        String extracted = readAll(processor.getDocumentReader(docx.toFile(), "docx"));

        assertTrue(extracted.contains("Synthetic DOCX paragraph about UPI payments."));
        Files.delete(docx); // handle released after the reader is closed
    }

    @Test
    void docx_malformedFileFailsConstructionAndReleasesFileHandle() throws Exception {
        Path malformed = tempDir.resolve("malformed.docx");
        Files.writeString(malformed, "this is not a zip/OOXML package", StandardCharsets.UTF_8);

        assertThrows(Exception.class, () -> processor.getDocumentReader(malformed.toFile(), "docx"));

        // On Windows a leaked FileInputStream would make both operations fail.
        Path moved = tempDir.resolve("moved-malformed.docx");
        Files.move(malformed, moved);
        Files.delete(moved);
        assertFalse(Files.exists(moved));
    }

    @Test
    void docx_malformedFileClosesStreamWhenDocumentConstructionFails() throws Exception {
        Path malformed = tempDir.resolve("malformed-tracked.docx");
        Files.writeString(malformed, "not a docx", StandardCharsets.UTF_8);
        TrackingFactory factory = new TrackingFactory();

        assertThrows(Exception.class, () -> StreamingDocumentProcessor.openDocxReader(malformed.toFile(), factory));

        assertTrue(factory.streamClosed.get(), "input stream must be closed");
    }

    @Test
    void docx_uncheckedDocumentConstructorFailureClosesStreamAndPreservesException() throws Exception {
        Path docx = writeDocx("doc-ctor-unchecked.docx", "text");
        IllegalStateException injected = new IllegalStateException("injected XWPFDocument failure");
        TrackingFactory factory = new TrackingFactory() {
            @Override
            public XWPFDocument openDocument(InputStream in) {
                throw injected;
            }
        };

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
            () -> StreamingDocumentProcessor.openDocxReader(docx.toFile(), factory));

        assertSame(injected, thrown);
        assertTrue(factory.streamClosed.get());
        Files.delete(docx);
    }

    @Test
    void docx_checkedDocumentConstructorFailureClosesStreamAndPreservesException() throws Exception {
        Path docx = writeDocx("doc-ctor-checked.docx", "text");
        IOException injected = new IOException("injected XWPFDocument I/O failure");
        TrackingFactory factory = new TrackingFactory() {
            @Override
            public XWPFDocument openDocument(InputStream in) throws IOException {
                throw injected;
            }
        };

        IOException thrown = assertThrows(IOException.class,
            () -> StreamingDocumentProcessor.openDocxReader(docx.toFile(), factory));

        assertSame(injected, thrown);
        assertTrue(factory.streamClosed.get());
        Files.delete(docx);
    }

    @Test
    void docx_extractorConstructorFailureClosesDocumentAndStream() throws Exception {
        Path docx = writeDocx("extractor-ctor.docx", "text");
        RuntimeException injected = new RuntimeException("injected XWPFWordExtractor failure");
        TrackingFactory factory = new TrackingFactory() {
            @Override
            public XWPFWordExtractor createExtractor(XWPFDocument document) {
                throw injected;
            }
        };

        RuntimeException thrown = assertThrows(RuntimeException.class,
            () -> StreamingDocumentProcessor.openDocxReader(docx.toFile(), factory));

        assertSame(injected, thrown);
        assertTrue(factory.documentClosed.get(), "XWPFDocument must be closed");
        assertTrue(factory.streamClosed.get(), "input stream must be closed");
        Files.delete(docx);
    }

    @Test
    void docx_textExtractionFailureClosesExtractorDocumentAndStream() throws Exception {
        Path docx = writeDocx("extraction.docx", "text");
        RuntimeException injected = new RuntimeException("injected getText failure");
        TrackingFactory factory = new TrackingFactory() {
            @Override
            public String extractText(XWPFWordExtractor extractor) {
                throw injected;
            }
        };

        RuntimeException thrown = assertThrows(RuntimeException.class,
            () -> StreamingDocumentProcessor.openDocxReader(docx.toFile(), factory));

        assertSame(injected, thrown);
        assertTrue(factory.extractorClosed.get(), "extractor must be closed");
        assertTrue(factory.documentClosed.get(), "XWPFDocument must be closed");
        assertTrue(factory.streamClosed.get(), "input stream must be closed");
        Files.delete(docx);
    }

    @Test
    void docx_cleanupFailurePreservesOriginalFailureAndKeepsClosingRemainingResources() throws Exception {
        Path docx = writeDocx("cleanup-failure.docx", "text");
        RuntimeException injected = new RuntimeException("injected getText failure");
        IOException extractorCloseFailure = new IOException("injected extractor close failure");
        IOException streamCloseFailure = new IOException("injected stream close failure");
        TrackingFactory factory = new TrackingFactory() {
            @Override
            public String extractText(XWPFWordExtractor extractor) {
                // Armed only now: POI itself closes the input stream while
                // constructing XWPFDocument, so only cleanup closes are affected.
                extractorCloseFailure = extractorCloseFailureToInject;
                streamCloseFailure = streamCloseFailureToInject;
                throw injected;
            }
        };
        factory.extractorCloseFailureToInject = extractorCloseFailure;
        factory.streamCloseFailureToInject = streamCloseFailure;

        RuntimeException thrown = assertThrows(RuntimeException.class,
            () -> StreamingDocumentProcessor.openDocxReader(docx.toFile(), factory));

        assertSame(injected, thrown);
        assertArrayEquals(new Throwable[] {extractorCloseFailure, streamCloseFailure}, thrown.getSuppressed());
        assertTrue(factory.documentClosed.get(), "document closed despite earlier close failure");
        assertTrue(factory.streamClosed.get(), "stream close was attempted");
    }

    @Test
    void docx_returnedReaderOwnsResourcesUntilClosed() throws Exception {
        Path docx = writeDocx("ownership.docx", "Owned until close.");
        TrackingFactory factory = new TrackingFactory();

        Reader reader = StreamingDocumentProcessor.openDocxReader(docx.toFile(), factory);

        // POI buffers the package and closes the input stream itself inside the
        // XWPFDocument constructor; the POI resources must stay open.
        assertFalse(factory.documentClosed.get(), "no premature closure of document");
        assertFalse(factory.extractorClosed.get(), "no premature closure of extractor");

        String extracted = readAll(reader); // closes the reader

        assertTrue(extracted.contains("Owned until close."));
        assertTrue(factory.extractorClosed.get());
        assertTrue(factory.documentClosed.get());
        assertTrue(factory.streamClosed.get());
        reader.close(); // idempotent
        Files.delete(docx);
    }

    @Test
    void docx_readerCloseClosesAllResourcesEvenWhenOneCloseFails() throws Exception {
        Path docx = writeDocx("reader-close-failure.docx", "text");
        TrackingFactory factory = new TrackingFactory();
        IOException extractorCloseFailure = new IOException("injected extractor close failure");
        factory.extractorCloseFailure = extractorCloseFailure;

        Reader reader = StreamingDocumentProcessor.openDocxReader(docx.toFile(), factory);
        IOException thrown = assertThrows(IOException.class, reader::close);

        assertSame(extractorCloseFailure, thrown);
        assertTrue(factory.documentClosed.get());
        assertTrue(factory.streamClosed.get());
        Files.delete(docx);
    }

    /**
     * Writes a minimal valid DOCX package with java.util.zip. POI's own DOCX
     * writer is not used: it is not needed by production code and is affected
     * by the project's resolved commons-compress version.
     */
    private Path writeDocx(String name, String paragraph) throws IOException {
        Path path = tempDir.resolve(name);
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(path))) {
            putEntry(zip, "[Content_Types].xml", """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
                </Types>""");
            putEntry(zip, "_rels/.rels", """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
                </Relationships>""");
            putEntry(zip, "word/document.xml", """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                  <w:body><w:p><w:r><w:t>%s</w:t></w:r></w:p></w:body>
                </w:document>""".formatted(paragraph));
        }
        return path;
    }

    private static void putEntry(ZipOutputStream zip, String entryName, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(entryName));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    /** Real POI resources wrapped so close() calls are observable and can be made to fail. */
    private static class TrackingFactory implements StreamingDocumentProcessor.DocxResourceFactory {
        final AtomicBoolean streamClosed = new AtomicBoolean();
        final AtomicBoolean documentClosed = new AtomicBoolean();
        final AtomicBoolean extractorClosed = new AtomicBoolean();
        IOException streamCloseFailure;
        IOException extractorCloseFailure;
        IOException streamCloseFailureToInject;
        IOException extractorCloseFailureToInject;

        @Override
        public InputStream openStream(File file) throws IOException {
            return new FilterInputStream(new FileInputStream(file)) {
                @Override
                public void close() throws IOException {
                    streamClosed.set(true);
                    super.close();
                    if (streamCloseFailure != null) {
                        throw streamCloseFailure;
                    }
                }
            };
        }

        @Override
        public XWPFDocument openDocument(InputStream in) throws IOException {
            return new XWPFDocument(in) {
                @Override
                public void close() throws IOException {
                    documentClosed.set(true);
                    super.close();
                }
            };
        }

        @Override
        public XWPFWordExtractor createExtractor(XWPFDocument document) {
            return new XWPFWordExtractor(document) {
                @Override
                public void close() throws IOException {
                    extractorClosed.set(true);
                    super.close();
                    if (extractorCloseFailure != null) {
                        throw extractorCloseFailure;
                    }
                }
            };
        }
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