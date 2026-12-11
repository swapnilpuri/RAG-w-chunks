package com.learning.rag.processor;

import com.learning.rag.config.IngestionSafetyProperties;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;

@Component
@Slf4j
public class StreamingDocumentProcessor {

    private final DocumentSafetyInspector safety;

    /** The default ingestion safety limits (used by tests and tools that build the processor directly). */
    public StreamingDocumentProcessor() {
        this(new IngestionSafetyProperties());
    }

    /**
     * M1.4 (SEC-005): every file passes the {@link DocumentSafetyInspector} before a parser sees it. POI's own
     * zip-bomb guard is configured from the same limits (defence in depth; ZipSecureFile settings are
     * JVM-wide).
     */
    @Autowired
    public StreamingDocumentProcessor(IngestionSafetyProperties limits) {
        this.safety = new DocumentSafetyInspector(limits);
        ZipSecureFile.setMinInflateRatio(1.0d / limits.getMaxCompressionRatio());
        ZipSecureFile.setMaxEntrySize(limits.getMaxExpandedSize().toBytes());
    }

    /**
     * Get a Reader for the document without forcing the ingestion service to
     * keep all chunks and embeddings in memory at once. Parser behavior still
     * varies by file format: text/Markdown can stream directly, while PDF/DOCX
     * and XLSX rely on their parser libraries internally.
     *
     * @throws UnsafeDocumentException when the file breaks an ingestion safety limit (M1.4, SEC-005)
     */
    public Reader getDocumentReader(File file, String fileType) throws IOException {
        log.debug("Creating reader for file type: {}", fileType);
        safety.inspect(file, fileType);

        return switch (fileType.toLowerCase()) {
            case "txt", "md", "markdown" -> getTextReader(file);
            case "pdf" -> getPdfReader(file);
            case "docx" -> getDocxReader(file);
            case "xlsx" -> getXlsxReader(file);
            default -> throw new IllegalArgumentException("Unsupported file type: " + fileType);
        };
    }

    private Reader getTextReader(File file) throws IOException {
        return new BufferedReader(
            new InputStreamReader(
                new FileInputStream(file),
                StandardCharsets.UTF_8
            )
        );
    }

    /**
     * Create reader for PDF files. PDFBox loads/manages the PDF document, but
     * this reader extracts text page by page instead of materializing one large
     * text string up front.
     */
    private Reader getPdfReader(File file) throws IOException {
        PDDocument document = Loader.loadPDF(file);
        try {
            int pages = document.getNumberOfPages();
            int maxPages = safety.limits().getMaxPdfPages();
            if (pages > maxPages) {
                throw new UnsafeDocumentException(UnsafeDocumentException.Reason.DOCUMENT_LIMIT_EXCEEDED, "the PDF has "
                        + pages + " pages; the limit (rag.ingestion.safety.max-pdf-pages) is " + maxPages);
            }
            return new PdfStreamReader(document);
        } catch (Throwable failure) {
            // The first page is extracted in the constructor; release the document if that fails (Batch 2B).
            closeAll(failure, document);
            throw failure;
        }
    }

    private Reader getDocxReader(File file) throws IOException {
        return openDocxReader(file, DocxResourceFactory.DEFAULT);
    }

    /**
     * Opens a DOCX reader. On success the returned reader owns the input stream,
     * the XWPFDocument and the extractor, and releases them when it is closed.
     * If any step fails (checked or unchecked), every resource initialized so
     * far is closed before the original failure is rethrown; cleanup failures
     * are attached to it as suppressed exceptions.
     */
    static Reader openDocxReader(File file, DocxResourceFactory factory) throws IOException {
        InputStream in = null;
        XWPFDocument document = null;
        XWPFWordExtractor extractor = null;
        try {
            in = factory.openStream(file);
            document = factory.openDocument(in);
            extractor = factory.createExtractor(document);
            String text = factory.extractText(extractor);
            return new DocxStreamReader(text, extractor, document, in);
        } catch (Throwable failure) {
            closeAll(failure, extractor, document, in);
            throw failure;
        }
    }

    /**
     * Closes each resource in order, even if an earlier close fails. Close
     * failures are added as suppressed exceptions to {@code primary}.
     */
    private static void closeAll(Throwable primary, AutoCloseable... resources) {
        for (AutoCloseable resource : resources) {
            if (resource == null) {
                continue;
            }
            try {
                resource.close();
            } catch (Throwable closeFailure) {
                if (closeFailure != primary) {
                    primary.addSuppressed(closeFailure);
                }
            }
        }
    }

    /**
     * Creates the DOCX resources. Package-private so tests can inject failures
     * at each initialization step.
     */
    interface DocxResourceFactory {
        DocxResourceFactory DEFAULT = new DocxResourceFactory() { };

        default InputStream openStream(File file) throws IOException {
            return new FileInputStream(file);
        }

        default XWPFDocument openDocument(InputStream in) throws IOException {
            return new XWPFDocument(in);
        }

        default XWPFWordExtractor createExtractor(XWPFDocument document) throws IOException {
            return new XWPFWordExtractor(document);
        }

        default String extractText(XWPFWordExtractor extractor) throws IOException {
            return extractor.getText();
        }
    }

    private Reader getXlsxReader(File file) throws IOException {
        return openXlsxReader(file, XlsxResourceFactory.DEFAULT);
    }

    /**
     * Opens an XLSX reader (Batch 2B, resource release on failure). Like {@link #openDocxReader}, the text is extracted before
     * the reader takes ownership; if opening the workbook or extracting its text fails (checked or
     * unchecked), the workbook and the file handle are closed before the failure is rethrown.
     */
    static Reader openXlsxReader(File file, XlsxResourceFactory factory) throws IOException {
        InputStream in = null;
        XSSFWorkbook workbook = null;
        try {
            in = factory.openStream(file);
            workbook = factory.openWorkbook(in);
            String text = factory.extractText(workbook);
            return new XlsxStreamReader(text, workbook, in);
        } catch (Throwable failure) {
            closeAll(failure, workbook, in);
            throw failure;
        }
    }

    /** Creates the XLSX resources. Package-private so tests can inject failures at each step. */
    interface XlsxResourceFactory {
        XlsxResourceFactory DEFAULT = new XlsxResourceFactory() { };

        default InputStream openStream(File file) throws IOException {
            return new FileInputStream(file);
        }

        default XSSFWorkbook openWorkbook(InputStream in) throws IOException {
            return new XSSFWorkbook(in);
        }

        default String extractText(XSSFWorkbook workbook) {
            return extractWorkbookText(workbook);
        }
    }

    static String extractWorkbookText(XSSFWorkbook workbook) {
        StringBuilder allText = new StringBuilder();
        DataFormatter dataFormatter = new DataFormatter();

        for (int sheetIndex = 0; sheetIndex < workbook.getNumberOfSheets(); sheetIndex++) {
            Sheet sheet = workbook.getSheetAt(sheetIndex);
            allText.append("=== Sheet: ").append(sheet.getSheetName()).append(" ===\n\n");

            if (sheet.getPhysicalNumberOfRows() == 0) {
                allText.append("(Empty sheet)\n\n");
                continue;
            }

            for (Row row : sheet) {
                StringBuilder rowText = new StringBuilder();
                boolean hasContent = false;

                for (Cell cell : row) {
                    String cellValue = getCellValueAsString(cell, dataFormatter);

                    if (cellValue != null && !cellValue.trim().isEmpty()) {
                        if (hasContent) {
                            rowText.append(" | ");
                        }
                        rowText.append(cellValue.trim());
                        hasContent = true;
                    }
                }

                if (hasContent) {
                    allText.append(rowText).append("\n");
                }
            }

            allText.append("\n");
        }

        return allText.toString();
    }

    private static String getCellValueAsString(Cell cell, DataFormatter dataFormatter) {
        if (cell == null) {
            return "";
        }

        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> dataFormatter.formatCellValue(cell);
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> {
                try {
                    yield dataFormatter.formatCellValue(cell);
                } catch (Exception e) {
                    yield cell.getCellFormula();
                }
            }
            case BLANK -> "";
            case ERROR -> "ERROR:" + cell.getErrorCellValue();
            default -> "";
        };
    }

    private static class PdfStreamReader extends Reader {
        private final PDDocument document;
        private final PDFTextStripper stripper;
        private int currentPage = 1;
        private StringReader currentPageReader;
        private final int totalPages;

        public PdfStreamReader(PDDocument document) throws IOException {
            this.document = document;
            this.totalPages = document.getNumberOfPages();
            this.stripper = new PDFTextStripper();
            loadNextPage();
        }

        private void loadNextPage() throws IOException {
            if (currentPage <= totalPages) {
                stripper.setStartPage(currentPage);
                stripper.setEndPage(currentPage);
                String pageText = stripper.getText(document);
                currentPageReader = new StringReader(pageText);
                currentPage++;
            } else {
                currentPageReader = null;
            }
        }

        @Override
        public int read(char[] cbuf, int off, int len) throws IOException {
            if (currentPageReader == null) {
                return -1;
            }

            int charsRead = currentPageReader.read(cbuf, off, len);

            if (charsRead == -1) {
                loadNextPage();
                if (currentPageReader != null) {
                    return read(cbuf, off, len);
                }
                return -1;
            }

            return charsRead;
        }

        private boolean closed;

        @Override
        public void close() throws IOException {
            if (closed) {
                return;
            }
            closed = true;
            if (currentPageReader != null) {
                currentPageReader.close();
            }
            document.close();
        }
    }

    /**
     * Owns the extractor, document and input stream passed to it. The
     * constructor does no work that can fail, so ownership transfers only once
     * all resources and the text are ready.
     */
    private static class DocxStreamReader extends Reader {
        private final StringReader textReader;
        private final XWPFWordExtractor extractor;
        private final XWPFDocument document;
        private final InputStream in;
        private boolean closed;

        DocxStreamReader(String text, XWPFWordExtractor extractor, XWPFDocument document, InputStream in) {
            this.textReader = new StringReader(text);
            this.extractor = extractor;
            this.document = document;
            this.in = in;
        }

        @Override
        public int read(char[] cbuf, int off, int len) throws IOException {
            return textReader.read(cbuf, off, len);
        }

        /**
         * Closes every owned resource even if one of them fails; the first
         * failure is thrown with later ones suppressed. Idempotent.
         */
        @Override
        public void close() throws IOException {
            if (closed) {
                return;
            }
            closed = true;
            textReader.close();
            IOException failure = null;
            for (AutoCloseable resource : new AutoCloseable[] {extractor, document, in}) {
                try {
                    resource.close();
                } catch (Exception e) {
                    if (failure == null) {
                        failure = (e instanceof IOException io) ? io : new IOException(e);
                    } else {
                        failure.addSuppressed(e);
                    }
                }
            }
            if (failure != null) {
                throw failure;
            }
        }
    }

    /** Owns the workbook and the input stream; the text was extracted before construction. */
    private static class XlsxStreamReader extends Reader {
        private final StringReader textReader;
        private final XSSFWorkbook workbook;
        private final InputStream in;
        private boolean closed;

        XlsxStreamReader(String text, XSSFWorkbook workbook, InputStream in) {
            this.textReader = new StringReader(text);
            this.workbook = workbook;
            this.in = in;
        }

        @Override
        public int read(char[] cbuf, int off, int len) throws IOException {
            return textReader.read(cbuf, off, len);
        }

        /** Closes the workbook and the stream even if one fails; idempotent. */
        @Override
        public void close() throws IOException {
            if (closed) {
                return;
            }
            closed = true;
            textReader.close();
            IOException failure = null;
            for (AutoCloseable resource : new AutoCloseable[] {workbook, in}) {
                try {
                    resource.close();
                } catch (Exception e) {
                    if (failure == null) {
                        failure = (e instanceof IOException io) ? io : new IOException(e);
                    } else {
                        failure.addSuppressed(e);
                    }
                }
            }
            if (failure != null) {
                throw failure;
            }
        }
    }
}