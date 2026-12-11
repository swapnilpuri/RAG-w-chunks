package com.learning.rag.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * Ingestion safety limits for untrusted files (M1.4, SEC-005, AC-FR-KB-021), validated at startup. A file
 * that exceeds a limit is refused before it reaches a parser (or, for the page count, before any page is
 * extracted) and its job is FAILED with a non-retryable reason code. The defaults admit the 50 MB
 * heap-bounded text ingestion (AC-M1.2-07) and ordinary office documents.
 */
@Data
@Component
@Validated
@ConfigurationProperties(prefix = "rag.ingestion.safety")
public class IngestionSafetyProperties {

    /** Largest accepted file on disk, any type. */
    @NotNull
    private DataSize maxFileSize = DataSize.ofMegabytes(100);

    /** Largest total inflated size of a DOCX/XLSX archive (all entries). */
    @NotNull
    private DataSize maxExpandedSize = DataSize.ofMegabytes(200);

    /** Largest inflated-to-on-disk size ratio of a DOCX/XLSX archive (checked once 1 MiB has been inflated). */
    @Min(2)
    @Max(10_000)
    private int maxCompressionRatio = 100;

    /** Most entries in a DOCX/XLSX archive. */
    @Min(1)
    @Max(1_000_000)
    private int maxArchiveEntries = 10_000;

    /** Most pages in a PDF. */
    @Min(1)
    @Max(1_000_000)
    private int maxPdfPages = 2_000;
}
