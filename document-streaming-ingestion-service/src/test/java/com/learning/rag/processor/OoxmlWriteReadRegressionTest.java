package com.learning.rag.processor;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.io.Reader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Permanent ARCH-002 regression test (M1.4, HD-08b). With POI 5.2.5 and the then-pinned commons-compress 1.24.0,
 * POI's OOXML <em>writers</em> failed at runtime with {@code NoSuchMethodError:
 * ZipArchiveOutputStream.putArchiveEntry(ZipArchiveEntry)}, so test fixtures had to be built with java.util.zip.
 * This test writes a DOCX and an XLSX with POI on the resolved classpath and reads both back through the
 * production processor.
 */
class OoxmlWriteReadRegressionTest {

    @TempDir
    Path dir;

    @Test
    void theResolvedCommonsCompressHasTheMethodPoiWritesWith() throws Exception {
        assertThat(ZipArchiveOutputStream.class.getMethod("putArchiveEntry", ZipArchiveEntry.class)).isNotNull();
    }

    @Test
    void poiWritesADocxThatTheProcessorReadsBack() throws Exception {
        Path docx = dir.resolve("written.docx");
        try (XWPFDocument doc = new XWPFDocument(); OutputStream out = Files.newOutputStream(docx)) {
            doc.createParagraph().createRun().setText("Written by POI, read by the processor.");
            doc.write(out);
        }
        assertThat(read(docx, "docx")).contains("Written by POI, read by the processor.");
    }

    @Test
    void poiWritesAnXlsxThatTheProcessorReadsBack() throws Exception {
        Path xlsx = dir.resolve("written.xlsx");
        try (XSSFWorkbook workbook = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(xlsx)) {
            workbook.createSheet("Regression").createRow(0).createCell(0).setCellValue("ARCH-002 cell");
            workbook.write(out);
        }
        assertThat(read(xlsx, "xlsx")).contains("=== Sheet: Regression ===").contains("ARCH-002 cell");
    }

    private static String read(Path file, String type) throws Exception {
        StringWriter out = new StringWriter();
        try (Reader reader = new StreamingDocumentProcessor().getDocumentReader(file.toFile(), type)) {
            reader.transferTo(out);
        }
        return out.toString();
    }
}
