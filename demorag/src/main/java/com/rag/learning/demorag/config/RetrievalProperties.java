package com.rag.learning.demorag.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * Retrieval settings (M1.1-C, DEF-002 retrieval portion, HD-01), validated at startup: an invalid
 * combination stops the service instead of silently degrading recall.
 *
 * <p>Two-stage search: stage 1 asks the HNSW index on {@code embedding::halfvec(3072)} (cosine) for
 * {@link #candidates} nearest candidates with the transaction-local {@code hnsw.ef_search} set to
 * {@link #efSearch}; stage 2 re-scores those candidates exactly against the full-precision
 * {@code vector(3072)} column (cosine distance), orders them deterministically and only then applies
 * {@link #similarityThreshold} and {@link #topK}. Similarity is {@code 1 - cosine distance}.
 */
@Data
@Component
@Validated
@ConfigurationProperties(prefix = "rag.retrieval")
public class RetrievalProperties {

    /** pgvector's upper bound for hnsw.ef_search. */
    public static final int MAX_EF_SEARCH = 1000;

    /** How retrieval searches. */
    public enum Mode {
        /** HNSW candidates on the halfvec expression, then exact full-precision rerank (default). */
        ANN,
        /** Exact full-precision cosine search over all embedded chunks (reference path; no index). */
        EXACT
    }

    /** Final number of chunks handed to the prompt. */
    @Min(1)
    private int topK = 5;

    /** Stage-1 candidates re-scored exactly in stage 2; at least topK. */
    @Min(1)
    @Max(MAX_EF_SEARCH)
    private int candidates = 40;

    /** Transaction-local hnsw.ef_search for stage 1; at least candidates (pgvector maximum 1000). */
    @Min(1)
    @Max(MAX_EF_SEARCH)
    private int efSearch = 100;

    /** Minimum cosine similarity (1 - cosine distance), applied after the exact rerank. */
    private double similarityThreshold = 0.3;

    @NotNull
    private Mode mode = Mode.ANN;

    /**
     * When the ANN index is missing or not valid (for example after the documented index rollback),
     * search exactly and log the reason; when false, retrieval fails instead.
     */
    private boolean fallbackToExact = true;

    /** Enhanced strategy: add the neighbouring chunks of each match (after all matches; DEF-015). */
    private boolean fetchAdjacentChunks = true;

    /** Neighbours on each side of a match (Enhanced strategy); bounded so adjacency stays one small query. */
    @Min(0)
    @Max(5)
    private int adjacentChunkCount = 1;

    // Batch 2B (DEF-021): the inert enable-reranking key and the character-based max-context-length (now
    // rag.prompt.max-context-tokens, used by both strategies) were removed; unknown keys fail startup.

    @AssertTrue(message = "rag.retrieval.candidates must be greater than or equal to rag.retrieval.top-k")
    public boolean isCandidatesAtLeastTopK() {
        return candidates >= topK;
    }

    @AssertTrue(message = "rag.retrieval.ef-search must be greater than or equal to rag.retrieval.candidates")
    public boolean isEfSearchAtLeastCandidates() {
        return efSearch >= candidates;
    }

    @AssertTrue(message = "rag.retrieval.similarity-threshold must be a finite cosine similarity between -1 and 1")
    public boolean isSimilarityThresholdValid() {
        return Double.isFinite(similarityThreshold) && similarityThreshold >= -1.0 && similarityThreshold <= 1.0;
    }
}
