package com.learning.rag.processor;

import com.learning.rag.service.CanonicalText;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;

import java.io.IOException;
import java.io.OutputStream;
import java.io.Reader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;

/**
 * Produces the golden extraction fixtures of {@link GoldenExtractionTest} (M1.4 closing the AC-FR-KB-005 gap).
 * Not a test: it was run once and its output is committed under
 * {@code src/test/resources/golden/} (inputs/ and expected/), so later parser or dependency changes show up as
 * test failures instead of silently changing the fixtures. Text and Markdown inputs are written verbatim here;
 * PDF, DOCX and XLSX inputs are written by PDFBox 3.0.8 and POI 5.5.1 (HD-08b).
 *
 * <p>Expected outputs are the canonical text ({@link CanonicalText}) of the processor's extraction. They were
 * reviewed by hand against the inputs when generated; regenerate them only deliberately, with a review.
 *
 * <pre>java -cp &lt;test classpath&gt; com.learning.rag.processor.GoldenFixtureGenerator &lt;golden dir&gt; [inputs|expected]</pre>
 */
public final class GoldenFixtureGenerator {

    private GoldenFixtureGenerator() {
    }

    public static void main(String[] args) throws IOException {
        Path golden = Path.of(args[0]);
        String what = args.length > 1 ? args[1] : "inputs";
        if ("inputs".equals(what)) {
            writeInputs(golden.resolve("inputs"));
        } else {
            writeExpected(golden.resolve("inputs"), golden.resolve("expected"));
        }
    }

    static void writeInputs(Path in) throws IOException {
        Files.createDirectories(in);
        Files.writeString(in.resolve("plain-ascii.txt"), """
                Synthetic release notes for the payment gateway.

                Version 2.4 adds idempotency keys to refund requests.
                Version 2.5 retires the legacy settlement endpoint.
                """, StandardCharsets.UTF_8);
        // CRLF line endings, leading blank lines, trailing spaces, accented Latin, CJK and a supplementary character.
        Files.writeString(in.resolve("crlf-unicode.txt"),
                "\r\n\r\nCafé onboarding checklist   \r\n- Badge pickup at 東京 office\r\n- Welcome kit 😀\r\nEnd.\r\n",
                StandardCharsets.UTF_8);
        Files.writeString(in.resolve("headings-lists.md"), """
                # Loyalty programme

                ## Tiers

                1. Bronze: 1 point per dollar.
                2. Silver: 1.5 points per dollar.
                3. Gold: 2 points per dollar.

                * Points expire after 24 months.
                * Partners: airline, hotel.
                """, StandardCharsets.UTF_8);
        Files.writeString(in.resolve("table-code.md"), """
                ## Incident summary

                | Id | Severity | Owner |
                |----|----------|-------|
                | INC-7 | High | Payments |

                ```sql
                SELECT id FROM incidents WHERE severity = 'High';
                ```
                """, StandardCharsets.UTF_8);

        pdf(in.resolve("single-page.pdf"), List.of(List.of(
                "Architecture decision ADR-0007.",
                "Context: retries must be idempotent.",
                "Decision: use idempotency keys.")));
        pdf(in.resolve("two-pages.pdf"), List.of(
                List.of("Page one: credit risk model overview.", "Scores range from 300 to 850."),
                List.of("Page two: review cadence is quarterly.")));

        try (XWPFDocument doc = new XWPFDocument(); OutputStream out = Files.newOutputStream(in.resolve("paragraphs.docx"))) {
            doc.createParagraph().createRun().setText("HR onboarding guide");
            doc.createParagraph().createRun().setText("New starters receive a laptop on day one.");
            doc.createParagraph().createRun().setText("Payroll questions go to the people team.");
            doc.write(out);
        }
        try (XWPFDocument doc = new XWPFDocument(); OutputStream out = Files.newOutputStream(in.resolve("table.docx"))) {
            doc.createParagraph().createRun().setText("Service owners");
            XWPFTable table = doc.createTable(3, 2);
            String[][] cells = {{"Service", "Owner"}, {"Gateway", "Payments team"}, {"Ledger", "Finance team"}};
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 2; c++) {
                    table.getRow(r).getCell(c).setText(cells[r][c]);
                }
            }
            doc.write(out);
        }

        try (XSSFWorkbook wb = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(in.resolve("one-sheet.xlsx"))) {
            XSSFSheet sheet = wb.createSheet("Applications");
            String[][] rows = {{"Application", "Owner"}, {"Payment Gateway", "Payments"}, {"Customer Loyalty", "Marketing"}};
            for (int r = 0; r < rows.length; r++) {
                XSSFRow row = sheet.createRow(r);
                for (int c = 0; c < rows[r].length; c++) {
                    row.createCell(c).setCellValue(rows[r][c]);
                }
            }
            wb.write(out);
        }
        try (XSSFWorkbook wb = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(in.resolve("two-sheets-numbers.xlsx"))) {
            XSSFSheet limits = wb.createSheet("Limits");
            XSSFRow header = limits.createRow(0);
            header.createCell(0).setCellValue("Portfolio");
            header.createCell(1).setCellValue("Limit");
            header.createCell(2).setCellValue("Active");
            header.createCell(3).setCellValue("Double");
            XSSFRow row = limits.createRow(1);
            row.createCell(0).setCellValue("Retail");
            row.createCell(1).setCellValue(250000);
            row.createCell(2).setCellValue(true);
            row.createCell(3).setCellFormula("B2*2");
            XSSFSheet dates = wb.createSheet("Reviews");
            CellStyle dateStyle = wb.createCellStyle();
            dateStyle.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("yyyy-mm-dd"));
            XSSFRow review = dates.createRow(0);
            review.createCell(0).setCellValue("Next review");
            review.createCell(1).setCellValue(LocalDate.of(2027, 1, 15));
            review.getCell(1).setCellStyle(dateStyle);
            wb.getCreationHelper().createFormulaEvaluator().evaluateAll();
            wb.write(out);
        }
    }

    private static void pdf(Path path, List<List<String>> pages) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            for (List<String> lines : pages) {
                PDPage page = new PDPage();
                doc.addPage(page);
                try (PDPageContentStream content = new PDPageContentStream(doc, page)) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    content.setLeading(16);
                    content.newLineAtOffset(72, 700);
                    for (String line : lines) {
                        content.showText(line);
                        content.newLine();
                    }
                    content.endText();
                }
            }
            doc.save(path.toFile());
        }
    }

    static void writeExpected(Path in, Path expected) throws IOException {
        Files.createDirectories(expected);
        StreamingDocumentProcessor processor = new StreamingDocumentProcessor();
        try (Stream<Path> files = Files.list(in)) {
            for (Path input : files.sorted().toList()) {
                Files.writeString(expected.resolve(input.getFileName() + ".txt"), extract(processor, input),
                        StandardCharsets.UTF_8);
            }
        }
    }

    /** The canonical text the ingestion pipeline hashes and chunks for this file. */
    static String extract(StreamingDocumentProcessor processor, Path input) throws IOException {
        String name = input.getFileName().toString();
        String type = name.substring(name.lastIndexOf('.') + 1);
        StringWriter out = new StringWriter();
        try (Reader reader = CanonicalText.reader(processor.getDocumentReader(input.toFile(), type))) {
            reader.transferTo(out);
        }
        return out.toString();
    }
}
