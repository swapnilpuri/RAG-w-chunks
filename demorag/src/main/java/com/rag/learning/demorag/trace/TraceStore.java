package com.rag.learning.demorag.trace;

import com.fasterxml.jackson.core.JsonProcessingException;

/**
 * Where {@link TraceWriter} stores a trace, on its background thread (ADR-0006 §3). Production uses
 * {@link JdbcTraceStore}; hermetic test contexts replace it with an in-memory store, so they never open a
 * database connection.
 */
public interface TraceStore {

    /** Stores one trace with the given capture mode; failures are thrown and counted by the writer. */
    void store(ExecutionTrace trace, TraceCapture capture) throws JsonProcessingException;
}
