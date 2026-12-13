package com.rag.learning.demorag.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * One piece of evidence placed in the prompt (DEF-019). {@code kind} is MATCH (retrieved, with its rank
 * and cosine similarity) or ADJACENT (a neighbouring chunk of a match, no rank or similarity). Content is
 * not repeated here; {@code documentId} and {@code chunkIndex} identify the chunk.
 *
 * <p>Citation fields (M3.1, additive; AC-M3.1-04, FR-CHK-014): {@code chunkId} names the stored chunk
 * ({@code GET /api/rag/v1/citations/{chunkId}} returns its text and span), {@code sourceStart}/{@code sourceEnd}
 * are its {@code [start, end)} offsets in the document's canonical text, and {@code spanStatus} is RESOLVED,
 * UNAVAILABLE (ingested before V4: no offsets) or INCONSISTENT (an integrity fault; never shown as resolved).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RagSource(int position, String kind, Integer rank, String documentId, String filename,
                        String fileType, int chunkIndex, Double similarity, String chunkId, Long sourceStart,
                        Long sourceEnd, String spanStatus) {

    /** Without the citation fields (M1–M2 shape). */
    public RagSource(int position, String kind, Integer rank, String documentId, String filename, String fileType,
                     int chunkIndex, Double similarity) {
        this(position, kind, rank, documentId, filename, fileType, chunkIndex, similarity, null, null, null, null);
    }
}
