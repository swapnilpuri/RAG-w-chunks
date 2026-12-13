package com.rag.learning.demorag.trace;

/** What an execution trace stores of the request and response (ADR-0006 §4, NFR-PRV-003). */
public enum TraceCapture {
    /** Ids, timings, counts and codes only. */
    NONE,
    /** The default: query and answer as length and SHA-256, chunks by id and score, never content. */
    REDACTED,
    /** Raw query and answer text; development profile on a loopback listener only. */
    FULL
}
