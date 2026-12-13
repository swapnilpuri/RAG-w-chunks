package com.rag.learning.demorag.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A resolved citation (M3.1, AC-M3.1-04, FR-CHK-014): the stored chunk a source names, its span in the
 * document's canonical text and its stored text. {@code spanStatus} RESOLVED means the offsets are present and
 * {@code sourceEnd - sourceStart} equals the length of {@code text}; UNAVAILABLE (no offsets, ingested before V4)
 * and INCONSISTENT are reported as such, never as resolved.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RagCitation(String chunkId, String documentId, String filename, String fileType, int chunkIndex,
                          String knowledgeBaseId, String embeddingProfileId, Long sourceStart, Long sourceEnd,
                          String spanStatus, String text) {
}
