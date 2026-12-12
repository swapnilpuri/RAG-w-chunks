package com.rag.learning.demorag.trace;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Collects the stages of one request (ADR-0006 §3) while the pipeline runs: name, start offset, duration and
 * a small detail map (counts, ids, scores, decisions; never chunk content). Not thread-safe: one request, one
 * thread. {@link #NOOP} records nothing.
 */
public class TraceRecorder {

    /** A recorder that keeps nothing (untraced requests, tests). */
    public static final TraceRecorder NOOP = new TraceRecorder(0) {
        @Override
        public void step(String name, long startNanos, Map<String, Object> detail) {
        }
    };

    /** One recorded stage. */
    public record Step(String name, int startedOffsetMs, int durationMs, Map<String, Object> detail) {
    }

    private final long originNanos;
    private final List<Step> steps = new ArrayList<>();

    public TraceRecorder(long originNanos) {
        this.originNanos = originNanos;
    }

    public static TraceRecorder startingNow() {
        return new TraceRecorder(System.nanoTime());
    }

    /** Records a stage that started at {@code startNanos} ({@link System#nanoTime()}) and ends now. */
    public void step(String name, long startNanos, Map<String, Object> detail) {
        long now = System.nanoTime();
        steps.add(new Step(name, millis(startNanos - originNanos), millis(now - startNanos),
                detail == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(detail))));
    }

    public List<Step> steps() {
        return List.copyOf(steps);
    }

    public long originNanos() {
        return originNanos;
    }

    private static int millis(long nanos) {
        return (int) Math.max(0, Math.min(Integer.MAX_VALUE, nanos / 1_000_000));
    }
}
