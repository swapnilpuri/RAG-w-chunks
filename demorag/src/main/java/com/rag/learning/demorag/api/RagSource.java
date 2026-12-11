package com.rag.learning.demorag.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * One piece of evidence placed in the prompt (DEF-019). {@code kind} is MATCH (retrieved, with its rank
 * and cosine similarity) or ADJACENT (a neighbouring chunk of a match, no rank or similarity). Content is
 * not repeated here; {@code documentId} and {@code chunkIndex} identify the chunk.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RagSource(int position, String kind, Integer rank, String documentId, String filename,
                        String fileType, int chunkIndex, Double similarity) {
}
