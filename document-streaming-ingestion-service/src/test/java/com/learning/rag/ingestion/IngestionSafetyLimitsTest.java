package com.learning.rag.ingestion;

import com.learning.rag.config.IngestionSafetyProperties;
import com.learning.rag.processor.StreamingDocumentProcessor;
import com.learning.rag.service.StreamingChunkingService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ingestion safety limits (M1.4, SEC-005, AC-FR-KB-021): crafted oversized, zip-bomb and mislabelled files are
 * refused with their reason code (the job's failure class), are not retryable, stage no document and make no
 * provider call. Positive controls show that ordinary files of every type, written by the real POI and PDFBox
 * writers, are still ingested.
 */
class IngestionSafetyLimitsTest {

    @TempDir
    Path dir;

    final InMemoryIngestionStore store = new InMemoryIngestionStore();
    final AtomicInteger embedCalls = new AtomicInteger();

    IngestionPipeline pipeline(Consumer<IngestionSafetyProperties> limits) {
        IngestionSafetyProperties properties = new IngestionSafetyProperties();
        limits.accept(properties);
        return new IngestionPipeline(store, new StreamingDocumentProcessor(properties), new StreamingChunkingService(),
                text -> {
                    embedCalls.incrementAndGet();
                    return IngestionPipelineTest.unit(text);
                }, new JsonMapper(), 3);
    }

    IngestionFailedException refused(Path file, String type, Consumer<IngestionSafetyProperties> limits) {
        try {
            pipeline(limits).ingest(file.toFile(), file.getFileName().toString(), type, "corr");
        } catch (IngestionFailedException e) {
            return e;
        }
        throw new AssertionError("expected " + file.getFileName() + " to be refused");
    }

    void assertRefused(Path file, String type, IngestionFailureClass reason, String messagePart,
                       Consumer<IngestionSafetyProperties> limits) {
        IngestionFailedException e = refused(file, type, limits);
        assertThat(e.failureClass()).as(file.getFileName().toString()).isEqualTo(reason);
        assertThat(reason.retryable()).isFalse();
        InMemoryIngestionStore.Job job = store.jobs.get(e.jobId());
        assertThat(job.status()).isEqualTo("FAILED");
        assertThat(job.failureClass()).isEqualTo(reason);
        assertThat(job.message()).contains(messagePart);
        assertThat(store.documents).isEmpty();
        assertThat(embedCalls.get()).isZero();
    }

    static final Consumer<IngestionSafetyProperties> DEFAULTS = p -> { };

    // ---------------------------------------------------------------- oversized

    @Test
    void aFileOverTheSizeLimitIsRefusedBeforeParsing() throws Exception {
        Path big = Files.writeString(dir.resolve("big.md"), "x".repeat(4096), StandardCharsets.UTF_8);
        assertRefused(big, "md", IngestionFailureClass.FILE_TOO_LARGE, "max-file-size",
                p -> p.setMaxFileSize(DataSize.ofKilobytes(2)));
        // The limit applies before the parser: a 4 KiB "PDF" that is not a PDF is refused by size, not parsed.
        Path notParsed = Files.write(dir.resolve("big.pdf"), new byte[4096]);
        assertRefused(notParsed, "pdf", IngestionFailureClass.FILE_TOO_LARGE, "max-file-size",
                p -> p.setMaxFileSize(DataSize.ofKilobytes(2)));
    }

    // ---------------------------------------------------------------- zip bombs

    @Test
    void aHighlyCompressedDocxIsRefusedAsAZipBomb() throws Exception {
        // 32 MiB of zeros deflate to roughly 32 KiB: a ratio near 1000, over the default limit of 100.
        Path bomb = docxPackage(dir.resolve("bomb.docx"), 32L << 20);
        assertThat(Files.size(bomb)).isLessThan(200_000);
        assertRefused(bomb, "docx", IngestionFailureClass.DECOMPRESSION_LIMIT_EXCEEDED, "max-compression-ratio", DEFAULTS);
    }

    @Test
    void aPackageThatInflatesBeyondTheExpandedSizeLimitIsRefused() throws Exception {
        Path large = xlsxPackage(dir.resolve("large.xlsx"), 3L << 20);
        assertRefused(large, "xlsx", IngestionFailureClass.DECOMPRESSION_LIMIT_EXCEEDED, "max-expanded-size",
                p -> {
                    p.setMaxExpandedSize(DataSize.ofMegabytes(2));
                    p.setMaxCompressionRatio(10_000);
                });
    }

    @Test
    void aPackageWithTooManyEntriesIsRefused() throws Exception {
        Path many = dir.resolve("many.docx");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(many))) {
            put(zip, "[Content_Types].xml", DOCX_CONTENT_TYPES);
            for (int i = 0; i < 20; i++) {
                put(zip, "word/media/part" + i + ".xml", "<x/>");
            }
        }
        assertRefused(many, "docx", IngestionFailureClass.DECOMPRESSION_LIMIT_EXCEEDED, "max-archive-entries",
                p -> p.setMaxArchiveEntries(10));
    }

    @Test
    void poisOwnZipBombGuardIsClassifiedAsADecompressionLimit() {
        IngestionPipeline.StageFailure failure = IngestionPipeline.extractionFailure(new IOException(
                "Zip bomb detected! The file would exceed the max. ratio of compressed file size to the size of the expanded data."));
        assertThat(failure.failureClass).isEqualTo(IngestionFailureClass.DECOMPRESSION_LIMIT_EXCEEDED);
        assertThat(IngestionPipeline.extractionFailure(new IOException("truncated")).failureClass)
                .isEqualTo(IngestionFailureClass.EXTRACTION_FAILED);
    }

    // ---------------------------------------------------------------- mislabelled

    @Test
    void contentPositivelyIdentifiedAsAnotherFormatIsMislabelled() throws Exception {
        Path pdf = pdf(dir.resolve("real.pdf"), 1);
        Path docx = poiDocx(dir.resolve("real.docx"), "A real word processing document.");
        Path xlsx = poiXlsx(dir.resolve("real.xlsx"), "A real workbook cell.");

        assertRefused(copy(pdf, "pdf-as.docx"), "docx", IngestionFailureClass.CONTENT_TYPE_MISMATCH, "PDF", DEFAULTS);
        assertRefused(copy(xlsx, "xlsx-as.docx"), "docx", IngestionFailureClass.CONTENT_TYPE_MISMATCH, "XLSX workbook", DEFAULTS);
        assertRefused(copy(docx, "docx-as.xlsx"), "xlsx", IngestionFailureClass.CONTENT_TYPE_MISMATCH, "DOCX document", DEFAULTS);
        assertRefused(copy(docx, "docx-as.pdf"), "pdf", IngestionFailureClass.CONTENT_TYPE_MISMATCH, "ZIP", DEFAULTS);
        assertRefused(copy(pdf, "pdf-as.md"), "md", IngestionFailureClass.CONTENT_TYPE_MISMATCH, "PDF", DEFAULTS);
        assertRefused(copy(xlsx, "xlsx-as.txt"), "txt", IngestionFailureClass.CONTENT_TYPE_MISMATCH, "ZIP", DEFAULTS);

        Path ole2 = Files.write(dir.resolve("legacy.xlsx"), new byte[] {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0,
                (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1, 0, 0, 0, 0});
        assertRefused(ole2, "xlsx", IngestionFailureClass.CONTENT_TYPE_MISMATCH, "OLE2", DEFAULTS);


        Path plainZip = dir.resolve("archive.docx");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(plainZip))) {
            put(zip, "readme.txt", "just a zip");
        }
        assertRefused(plainZip, "docx", IngestionFailureClass.CONTENT_TYPE_MISMATCH, "not a DOCX package", DEFAULTS);
    }

    // ---------------------------------------------------------------- document limits

    @Test
    void aPdfOverThePageLimitIsRefusedBeforeTextExtraction() throws Exception {
        Path pdf = pdf(dir.resolve("three-pages.pdf"), 3);
        assertRefused(pdf, "pdf", IngestionFailureClass.DOCUMENT_LIMIT_EXCEEDED, "max-pdf-pages", p -> p.setMaxPdfPages(2));
    }

    // ---------------------------------------------------------------- positive controls

    @Test
    void ordinaryFilesOfEveryTypeAreStillIngested() throws Exception {
        Path md = Files.writeString(dir.resolve("notes.md"),
                "# Notes\n\nA PDF file starts with %PDF- and a ZIP with PK; this text only mentions them.\n");
        Path txt = Files.writeString(dir.resolve("plain.txt"), "Plain text with unicode: café, naïve, 東京.\n");
        Path pdf = pdf(dir.resolve("ok.pdf"), 2);
        Path docx = poiDocx(dir.resolve("ok.docx"), "Quarterly report body text.");
        Path xlsx = poiXlsx(dir.resolve("ok.xlsx"), "Ledger cell text.");
        // Not a mismatch: NUL characters in text are removed by canonicalization (Batch 2B behaviour, kept).
        Path withNul = Files.write(dir.resolve("nul.txt"), new byte[] {'a', 'b', 0, 'c', ' ', 'd'});
        IngestionPipeline pipeline = pipeline(DEFAULTS);
        for (Path file : new Path[] {md, txt, pdf, docx, xlsx, withNul}) {
            String name = file.getFileName().toString();
            String type = name.substring(name.lastIndexOf('.') + 1);
            assertThat(pipeline.ingest(file.toFile(), name, type, "c").status()).as(name)
                    .isEqualTo(IngestionResult.Status.SUCCEEDED);
        }
        assertThat(store.documents).hasSize(6);
    }

    // ---------------------------------------------------------------- fixtures

    static final String DOCX_CONTENT_TYPES = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
              <Default Extension="xml" ContentType="application/xml"/>
              <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
            </Types>""";

    static final String XLSX_CONTENT_TYPES = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
              <Default Extension="xml" ContentType="application/xml"/>
              <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
            </Types>""";

    /** A DOCX-labelled package whose document part inflates to {@code zeros} zero bytes (streamed, not held). */
    static Path docxPackage(Path path, long zeros) throws IOException {
        return pack(path, DOCX_CONTENT_TYPES, "word/document.xml", zeros);
    }

    static Path xlsxPackage(Path path, long zeros) throws IOException {
        return pack(path, XLSX_CONTENT_TYPES, "xl/workbook.xml", zeros);
    }

    private static Path pack(Path path, String contentTypes, String part, long zeros) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(path))) {
            zip.setLevel(Deflater.BEST_COMPRESSION);
            put(zip, "[Content_Types].xml", contentTypes);
            zip.putNextEntry(new ZipEntry(part));
            byte[] block = new byte[1 << 16];
            for (long written = 0; written < zeros; written += block.length) {
                zip.write(block);
            }
            zip.closeEntry();
        }
        return path;
    }

    static void put(ZipOutputStream zip, String name, String text) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    static Path pdf(Path path, int pages) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            for (int i = 1; i <= pages; i++) {
                PDPage page = new PDPage();
                doc.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(doc, page)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    content.newLineAtOffset(72, 700);
                    content.showText("Synthetic page " + i + " of " + pages + ".");
                    content.endText();
                }
            }
            doc.save(path.toFile());
        }
        return path;
    }

    /** A DOCX written by POI itself (possible again since HD-08b; ARCH-002). */
    static Path poiDocx(Path path, String text) throws IOException {
        try (XWPFDocument doc = new XWPFDocument(); OutputStream out = Files.newOutputStream(path)) {
            doc.createParagraph().createRun().setText(text);
            doc.write(out);
        }
        return path;
    }

    /** An XLSX written by POI itself (possible again since HD-08b; ARCH-002). */
    static Path poiXlsx(Path path, String cell) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(path)) {
            workbook.createSheet("Data").createRow(0).createCell(0).setCellValue(cell);
            workbook.write(out);
        }
        return path;
    }

    Path copy(Path source, String name) throws IOException {
        return Files.copy(source, dir.resolve(name));
    }
}
