package com.learning.rag.processor;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.FileInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * XLSX handle release (Batch 2B package requirement; extraction robustness behind AC-M1.2-03): the file handle and the workbook are released when
 * opening the workbook fails, when text extraction fails (formerly inside the reader's constructor, which
 * leaked both), and when the reader is closed, also more than once.
 */
class XlsxResourceReleaseTest {

    @TempDir
    Path dir;

    Path workbook(String name, String cell) throws IOException {
        return com.learning.rag.support.OoxmlFixtures.xlsx(dir.resolve(name), "Data", cell);
    }

    class Tracking implements StreamingDocumentProcessor.XlsxResourceFactory {
        final AtomicBoolean streamClosed = new AtomicBoolean();
        final AtomicBoolean workbookClosed = new AtomicBoolean();

        @Override
        public InputStream openStream(File file) throws IOException {
            return new FilterInputStream(new FileInputStream(file)) {
                @Override
                public void close() throws IOException {
                    streamClosed.set(true);
                    super.close();
                }
            };
        }

        @Override
        public XSSFWorkbook openWorkbook(InputStream in) throws IOException {
            return new XSSFWorkbook(in) {
                @Override
                public void close() throws IOException {
                    workbookClosed.set(true);
                    super.close();
                }
            };
        }
    }

    @Test
    void aReaderOwnsAndReleasesTheWorkbookAndTheStream() throws Exception {
        Tracking factory = new Tracking();
        Reader reader = StreamingDocumentProcessor.openXlsxReader(workbook("ok.xlsx", "Synthetic cell").toFile(), factory);
        // (POI reads the whole stream when the workbook opens; the reader owns the workbook from then on.)
        assertThat(factory.workbookClosed).isFalse();
        StringBuilder text = new StringBuilder();
        char[] buffer = new char[64];
        for (int n; (n = reader.read(buffer)) >= 0; ) {
            text.append(buffer, 0, n);
        }
        reader.close();
        reader.close();
        assertThat(text.toString()).contains("=== Sheet: Data ===", "Synthetic cell");
        assertThat(factory.streamClosed).isTrue();
        assertThat(factory.workbookClosed).isTrue();
    }

    @Test
    void aWorkbookConstructorFailureClosesTheStream() throws Exception {
        Path broken = Files.writeString(dir.resolve("broken.xlsx"), "not a zip archive");
        Tracking factory = new Tracking();
        assertThatThrownBy(() -> StreamingDocumentProcessor.openXlsxReader(broken.toFile(), factory))
                .isInstanceOf(Exception.class);
        assertThat(factory.streamClosed).isTrue();
        Files.delete(broken); // would fail on Windows if the handle leaked
    }

    @Test
    void anExtractionFailureClosesTheWorkbookAndTheStreamAndKeepsTheFailure() throws Exception {
        Path ok = workbook("extract.xlsx", "x");
        IllegalStateException injected = new IllegalStateException("injected extraction failure");
        Tracking factory = new Tracking() {
            @Override
            public String extractText(XSSFWorkbook workbook) {
                throw injected;
            }
        };
        assertThatThrownBy(() -> StreamingDocumentProcessor.openXlsxReader(ok.toFile(), factory)).isSameAs(injected);
        assertThat(factory.workbookClosed).isTrue();
        assertThat(factory.streamClosed).isTrue();
        Files.delete(ok);
    }

    @Test
    void theProcessorReadsXlsxThroughTheSameReleasePath() throws Exception {
        Path ok = workbook("plain.xlsx", "Hello workbook");
        try (Reader reader = new StreamingDocumentProcessor().getDocumentReader(ok.toFile(), "xlsx")) {
            char[] buffer = new char[256];
            int n = reader.read(buffer);
            assertThat(new String(buffer, 0, n)).contains("Hello workbook");
        }
        Files.delete(ok);
    }
}
