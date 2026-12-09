package com.learning.rag.processor;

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
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;

@Component
@Slf4j
public class StreamingDocumentProcessor {

    /**
     * Get a Reader for the document without forcing the ingestion service to
     * keep all chunks and embeddings in memory at once. Parser behavior still
     * varies by file format: text/Markdown can stream directly, while PDF/DOCX
     * and XLSX rely on their parser libraries internally.
     */
    public Reader getDocumentReader(File file, String fileType) throws IOException {
        log.info("Creating reader for file type: {}", fileType);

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
        return new PdfStreamReader(document);
    }

    private Reader getDocxReader(File file) throws IOException {
        FileInputStream fis = new FileInputStream(file);
        XWPFDocument document = new XWPFDocument(fis);
        XWPFWordExtractor extractor = new XWPFWordExtractor(document);
        return new DocxStreamReader(extractor, fis, document);
    }

    private Reader getXlsxReader(File file) throws IOException {
        FileInputStream fis = new FileInputStream(file);
        XSSFWorkbook workbook = new XSSFWorkbook(fis);
        return new XlsxStreamReader(workbook, fis);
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

        @Override
        public void close() throws IOException {
            if (currentPageReader != null) {
                currentPageReader.close();
            }
            document.close();
        }
    }

    private static class DocxStreamReader extends Reader {
        private final StringReader textReader;
        private final XWPFWordExtractor extractor;
        private final FileInputStream fis;
        private final XWPFDocument document;

        public DocxStreamReader(XWPFWordExtractor extractor, FileInputStream fis, XWPFDocument document) {
            this.extractor = extractor;
            this.fis = fis;
            this.document = document;
            this.textReader = new StringReader(extractor.getText());
        }

        @Override
        public int read(char[] cbuf, int off, int len) throws IOException {
            return textReader.read(cbuf, off, len);
        }

        @Override
        public void close() throws IOException {
            textReader.close();
            extractor.close();
            document.close();
            fis.close();
        }
    }

    private static class XlsxStreamReader extends Reader {
        private final XSSFWorkbook workbook;
        private final FileInputStream fis;
        private final StringReader textReader;

        public XlsxStreamReader(XSSFWorkbook workbook, FileInputStream fis) {
            this.workbook = workbook;
            this.fis = fis;
            this.textReader = new StringReader(extractAllText());
        }

        private String extractAllText() {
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

        private String getCellValueAsString(Cell cell, DataFormatter dataFormatter) {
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

        @Override
        public int read(char[] cbuf, int off, int len) throws IOException {
            return textReader.read(cbuf, off, len);
        }

        @Override
        public void close() throws IOException {
            textReader.close();
            workbook.close();
            fis.close();
        }
    }
}