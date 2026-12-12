package com.learning.rag.processor;

import com.learning.rag.config.IngestionSafetyProperties;
import com.learning.rag.processor.UnsafeDocumentException.Reason;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;

/**
 * Checks an untrusted file against the ingestion safety limits before any parser sees it (M1.4, SEC-005,
 * AC-FR-KB-021). Detection is by content, not by extension:
 *
 * <ul>
 *   <li><b>Size:</b> the file on disk must not exceed {@code max-file-size}.</li>
 *   <li><b>Mislabelled content:</b> a file whose leading bytes positively identify a <em>different</em> format
 *       (a PDF, a ZIP/OOXML package or an OLE2 compound file under the wrong extension, or the other OOXML
 *       kind) is {@link Reason#CONTENT_TYPE_MISMATCH}. Bytes
 *       that match no known signature are left to the parser, which reports them as unreadable
 *       (EXTRACTION_FAILED), unchanged from Batch 2B.</li>
 *   <li><b>Zip bombs:</b> every DOCX/XLSX entry is really inflated (streamed, nothing kept) and counted. The
 *       package is refused when the inflated total exceeds {@code max-expanded-size}, when it exceeds
 *       {@code max-compression-ratio} times the file's size on disk (after a 1 MiB grace), or when it has
 *       more than {@code max-archive-entries} entries. Declared sizes in the archive are not trusted.</li>
 * </ul>
 *
 * <p>The PDF page limit is checked by the processor once PDFBox has read the page tree, before any text is
 * extracted. POI's own zip-bomb guard ({@code ZipSecureFile}) is configured from the same limits as defence in
 * depth. Messages name the limit and the observed value only, never content.
 */
public final class DocumentSafetyInspector {

    static final long RATIO_GRACE_BYTES = 1L << 20;
    private static final int SNIFF_BYTES = 8192;
    private static final int CONTENT_TYPES_MAX_BYTES = 1 << 20;

    private static final byte[] ZIP = {'P', 'K', 3, 4};
    private static final byte[] OLE2 = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1};
    private static final byte[] PDF = "%PDF-".getBytes(StandardCharsets.US_ASCII);

    /** OOXML main-part content types (document, template and macro-enabled variants). */
    private static final List<String> DOCX_MAIN = List.of(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.template.main+xml",
            "application/vnd.ms-word.document.macroenabled.main+xml",
            "application/vnd.ms-word.template.macroenabledtemplate.main+xml");
    private static final List<String> XLSX_MAIN = List.of(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.template.main+xml",
            "application/vnd.ms-excel.sheet.macroenabled.main+xml",
            "application/vnd.ms-excel.template.macroenabled.main+xml");

    enum Kind { PDF, ZIP, OLE2, UNKNOWN }

    private final IngestionSafetyProperties limits;

    public DocumentSafetyInspector(IngestionSafetyProperties limits) {
        this.limits = limits;
    }

    public IngestionSafetyProperties limits() {
        return limits;
    }

    /**
     * Refuses the file with an {@link UnsafeDocumentException} if it breaks a limit; returns normally otherwise.
     * Other I/O failures (unreadable file, malformed archive) propagate as plain {@link IOException}s.
     */
    public void inspect(File file, String fileType) throws IOException {
        long size = Files.size(file.toPath());
        long maxSize = limits.getMaxFileSize().toBytes();
        if (size > maxSize) {
            throw new UnsafeDocumentException(Reason.FILE_TOO_LARGE,
                    "the file has " + size + " bytes; the limit (rag.ingestion.safety.max-file-size) is " + maxSize);
        }
        byte[] head = head(file);
        Kind kind = kind(head);
        String type = fileType.toLowerCase(Locale.ROOT);
        switch (type) {
            case "txt", "md", "markdown" -> {
                // Text may legitimately mention "%PDF-"; only a leading signature identifies another format.
                // NUL characters alone are not a mismatch: canonicalization removes U+0000 (Batch 2B, accepted).
                if (kind == Kind.ZIP || kind == Kind.OLE2 || startsWith(head, PDF)) {
                    throw mismatch(type, kind.name());
                }
            }
            case "pdf" -> {
                if (kind == Kind.ZIP || kind == Kind.OLE2) {
                    throw mismatch(type, kind.name());
                }
            }
            case "docx", "xlsx" -> {
                if (kind == Kind.PDF || kind == Kind.OLE2) {
                    throw mismatch(type, kind.name());
                }
                if (kind == Kind.ZIP) {
                    inspectPackage(file, size, type);
                }
            }
            default -> {
                // Unsupported types are refused by the pipeline before inspection.
            }
        }
    }

    private void inspectPackage(File file, long sizeOnDisk, String type) throws IOException {
        long maxExpanded = limits.getMaxExpandedSize().toBytes();
        long maxRatio = limits.getMaxCompressionRatio();
        int maxEntries = limits.getMaxArchiveEntries();
        long total = 0;
        int entries = 0;
        String contentTypes = null;
        byte[] buffer = new byte[8192];
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(Files.newInputStream(file.toPath())))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > maxEntries) {
                    throw new UnsafeDocumentException(Reason.DECOMPRESSION_LIMIT_EXCEEDED, "the archive has more than "
                            + maxEntries + " entries (rag.ingestion.safety.max-archive-entries)");
                }
                boolean isContentTypes = "[Content_Types].xml".equals(entry.getName());
                ByteArrayOutputStream kept = isContentTypes ? new ByteArrayOutputStream() : null;
                int n;
                while ((n = zip.read(buffer)) > 0) {
                    total += n;
                    if (kept != null && kept.size() < CONTENT_TYPES_MAX_BYTES) {
                        kept.write(buffer, 0, Math.min(n, CONTENT_TYPES_MAX_BYTES - kept.size()));
                    }
                    if (total > maxExpanded) {
                        throw new UnsafeDocumentException(Reason.DECOMPRESSION_LIMIT_EXCEEDED, "the archive inflates to more than "
                                + maxExpanded + " bytes (rag.ingestion.safety.max-expanded-size)");
                    }
                    if (total > RATIO_GRACE_BYTES && total > maxRatio * Math.max(sizeOnDisk, 1)) {
                        throw new UnsafeDocumentException(Reason.DECOMPRESSION_LIMIT_EXCEEDED, "the archive inflates more than "
                                + maxRatio + " times its size on disk of " + sizeOnDisk
                                + " bytes (rag.ingestion.safety.max-compression-ratio)");
                    }
                }
                if (kept != null) {
                    contentTypes = kept.toString(StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
                }
            }
        } catch (ZipException e) {
            throw new IOException("the archive could not be read", e);
        }
        List<String> expected = "docx".equals(type) ? DOCX_MAIN : XLSX_MAIN;
        List<String> other = "docx".equals(type) ? XLSX_MAIN : DOCX_MAIN;
        if (contentTypes == null || expected.stream().noneMatch(contentTypes::contains)) {
            String found = contentTypes != null && other.stream().anyMatch(contentTypes::contains)
                    ? ("docx".equals(type) ? "an XLSX workbook" : "a DOCX document")
                    : "a ZIP archive that is not a " + type.toUpperCase(Locale.ROOT) + " package";
            throw mismatch(type, found);
        }
    }

    private static UnsafeDocumentException mismatch(String type, String found) {
        return new UnsafeDocumentException(Reason.CONTENT_TYPE_MISMATCH,
                "the ." + type + " file contains " + found);
    }

    private static byte[] head(File file) throws IOException {
        try (InputStream in = Files.newInputStream(file.toPath())) {
            return in.readNBytes(SNIFF_BYTES);
        }
    }

    static Kind kind(byte[] head) {
        if (startsWith(head, ZIP)) {
            return Kind.ZIP;
        }
        if (startsWith(head, OLE2)) {
            return Kind.OLE2;
        }
        // PDF readers accept the header within the first 1024 bytes.
        int pdf = indexOf(Arrays.copyOf(head, Math.min(head.length, 1024)), PDF);
        return pdf >= 0 ? Kind.PDF : Kind.UNKNOWN;
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        return data.length >= prefix.length && Arrays.equals(data, 0, prefix.length, prefix, 0, prefix.length);
    }

    private static int indexOf(byte[] data, byte[] pattern) {
        outer:
        for (int i = 0; i <= data.length - pattern.length; i++) {
            for (int j = 0; j < pattern.length; j++) {
                if (data[i + j] != pattern[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }
}
