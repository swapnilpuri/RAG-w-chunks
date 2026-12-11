package com.rag.learning.demorag.api;

/** Outcome of a successful (HTTP 200) RAG request. */
public enum RagStatus {
    /** The model answered from retrieved evidence. */
    ANSWERED,
    /** No chunk met the retrieval criteria: a deterministic abstention, no model call (DEF-014). */
    NO_EVIDENCE
}
