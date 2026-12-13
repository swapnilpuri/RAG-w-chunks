package com.rag.learning.demorag.support;

import com.rag.learning.demorag.trace.ExecutionTrace;
import com.rag.learning.demorag.trace.TraceCapture;
import com.rag.learning.demorag.trace.TraceStore;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** The in-memory trace store of database-free test contexts ({@link HermeticPersistenceOverride}). */
public final class RecordingTraceStore implements TraceStore {

    /** A stored trace and the capture mode it was stored with. */
    public record Stored(ExecutionTrace trace, TraceCapture capture) {
    }

    private final List<Stored> stored = new CopyOnWriteArrayList<>();

    @Override
    public void store(ExecutionTrace trace, TraceCapture capture) {
        stored.add(new Stored(trace, capture));
    }

    public List<Stored> stored() {
        return List.copyOf(stored);
    }
}
