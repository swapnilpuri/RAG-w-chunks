package com.rag.learning.demorag.service;

import lombok.Data;

/**
 * A document chunk returned from a similarity search, together with the
 * metadata of its owning document. Shared between {@link RagService} and
 * {@link EnhancedRagService} so both retrieval flows build LLM context from
 * the same shape.
 */
@Data
public class ChunkResult {
    private String id;
    private String documentId;
    private Integer chunkIndex;
    private String content;
    private Integer tokenCount;
    private String chunkMetadata;
    private String filename;
    private String fileType;
    private Integer totalChunks;
    private String docMetadata;

    /** The document's publication status (V3): READY; retrieval never returns PENDING documents. */
    private String documentStatus;

    /** Knowledge base of the chunk (V5, M3.2); always within the retrieval's access scope. */
    private String knowledgeBaseId;

    /** Source span in the document's canonical text (V4, FR-CHK-014); null for chunks ingested before V4. */
    private Long sourceStart;
    private Long sourceEnd;

    /** Registered embedding profile of the stored vector (V4, FR-EMB-004). */
    private String embeddingProfileId;

    /**
     * Cosine distance from the query embedding ({@code <=>} on the full-precision vector(3072) column,
     * after the exact rerank; M1.1-C). Null when the chunk wasn't retrieved via similarity search (e.g.
     * an adjacent chunk fetched by document id + index).
     */
    private Double distance;

    /**
     * Cosine similarity, {@code 1 - cosine distance}, in [-1, 1]. For unit-length embeddings it equals
     * the inner product the former NEGATIVE_INNER_PRODUCT search reported, so thresholds keep their
     * meaning. Defaults to 0.0 when distance is unknown.
     */
    public double getSimilarity() {
        return distance == null ? 0.0 : 1.0 - distance;
    }
}
