package com.learning.rag.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Chunking settings (Batch 2B, DEF-005/006/007, DEF-021), bound from {@code chunking.*} and validated at
 * startup. Sizes are in UTF-16 code units (Java {@code char}s), the unit the chunker measures in.
 *
 * <p>Constraints (checked at startup; an invalid combination stops the service):
 * <ul>
 *   <li>{@code chunk-overlap} is at most half of {@code chunk-size}, so every chunk adds new content;</li>
 *   <li>{@code chunk-size - boundary-lookback} exceeds both {@code chunk-overlap} and the canonical
 *       whitespace-run limit ({@value com.learning.rag.service.CanonicalText#MAX_WHITESPACE_RUN}), so a chunk
 *       always contains more than its overlap and never consists of whitespace only.</li>
 * </ul>
 */
@Data
@Validated
@ConfigurationProperties(prefix = "chunking")
public class ChunkingProperties {

    public static final int DEFAULT_CHUNK_SIZE = 1000;
    public static final int DEFAULT_CHUNK_OVERLAP = 200;
    public static final int DEFAULT_BUFFER_SIZE = 8192;
    public static final int DEFAULT_BOUNDARY_LOOKBACK = 100;

    /** Maximum chunk length. */
    @Min(16)
    @Max(100_000)
    private int chunkSize = DEFAULT_CHUNK_SIZE;

    /** Characters each chunk repeats from the end of its predecessor (+1 to keep a surrogate pair whole). */
    @Min(0)
    private int chunkOverlap = DEFAULT_CHUNK_OVERLAP;

    /** Read buffer of the streaming reader. */
    @Min(256)
    @Max(1_048_576)
    private int bufferSize = DEFAULT_BUFFER_SIZE;

    /** How far before the size limit the chunker looks for a sentence, line or word boundary. */
    @Min(0)
    private int boundaryLookback = DEFAULT_BOUNDARY_LOOKBACK;

    @AssertTrue(message = "chunking.chunk-overlap must be at most half of chunking.chunk-size")
    public boolean isOverlapAtMostHalfTheChunkSize() {
        return chunkOverlap <= chunkSize / 2;
    }

    @AssertTrue(message = "chunking.chunk-size minus chunking.boundary-lookback must exceed chunking.chunk-overlap "
            + "and the canonical whitespace-run limit")
    public boolean isLookbackCompatible() {
        int shortest = chunkSize - boundaryLookback;
        return shortest > chunkOverlap && shortest > com.learning.rag.service.CanonicalText.MAX_WHITESPACE_RUN;
    }
}
