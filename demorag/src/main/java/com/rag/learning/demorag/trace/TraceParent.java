package com.rag.learning.demorag.trace;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A W3C Trace Context {@code traceparent} (version 00) without a tracing library (ADR-0006 §2): 32 hex trace
 * id, 16 hex parent id, 2 hex flags. All-zero ids are invalid, as is any other version or format; an invalid
 * value is replaced, never echoed.
 */
public record TraceParent(String traceId, String spanId, boolean sampled) {

    private static final Pattern FORMAT = Pattern.compile("^00-([0-9a-f]{32})-([0-9a-f]{16})-([0-9a-f]{2})$");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String ZERO_TRACE = "0".repeat(32);
    private static final String ZERO_SPAN = "0".repeat(16);

    public TraceParent {
        if (traceId == null || !traceId.matches("[0-9a-f]{32}") || traceId.equals(ZERO_TRACE)
                || spanId == null || !spanId.matches("[0-9a-f]{16}") || spanId.equals(ZERO_SPAN)) {
            throw new IllegalArgumentException("invalid trace context");
        }
    }

    /** The parsed header, or null when it is absent or not a valid version-00 traceparent. */
    public static TraceParent parse(String header) {
        if (header == null || header.length() != 55) {
            return null;
        }
        Matcher m = FORMAT.matcher(header);
        if (!m.matches() || m.group(1).equals(ZERO_TRACE) || m.group(2).equals(ZERO_SPAN)) {
            return null;
        }
        return new TraceParent(m.group(1), m.group(2), (Integer.parseInt(m.group(3), 16) & 1) == 1);
    }

    /** A new trace with a random trace id and span id, sampled. */
    public static TraceParent newTrace() {
        return new TraceParent(randomHex(16), randomHex(8), true);
    }

    /** A child span of this trace (this service's span), keeping the trace id and the sampled flag. */
    public TraceParent child() {
        return new TraceParent(traceId, randomHex(8), sampled);
    }

    public String header() {
        return "00-" + traceId + "-" + spanId + "-" + (sampled ? "01" : "00");
    }

    private static String randomHex(int bytes) {
        byte[] b = new byte[bytes];
        String hex;
        do {
            RANDOM.nextBytes(b);
            hex = HexFormat.of().formatHex(b);
        } while (hex.chars().allMatch(c -> c == '0'));
        return hex;
    }
}
