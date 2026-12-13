package com.rag.learning.core.citation;

/**
 * Where a chunk's text lies in its document (FR-CHK-014): the half-open range {@code [start, end)} of UTF-16
 * code units in the document's <em>canonical text</em> (ingestion's {@code CanonicalText}: BOM and NUL
 * removed, CRLF/CR to LF, unpaired surrogates replaced, document trimmed, whitespace runs capped at 100).
 * Chunks are exact, untrimmed slices of that text, so the invariant is
 * {@code canonical.substring(start, end).equals(chunk.content)} and therefore {@code end - start} equals the
 * chunk's length.
 *
 * <p>Rows ingested before migration V4 have no offsets: their spans are {@link Status#UNAVAILABLE} and are
 * reported as such, never as resolved (ADR-0005 §6).
 */
public record SourceSpan(Long start, Long end) {

    public enum Status {
        /** Offsets present and consistent with the stored chunk text. */
        RESOLVED,
        /** No offsets stored (chunk ingested before V4; filled by a reprocess in M6.1). */
        UNAVAILABLE,
        /** Offsets stored but inconsistent with the stored text: an integrity fault, never shown as resolved. */
        INCONSISTENT
    }

    public SourceSpan {
        if ((start == null) != (end == null)) {
            throw new IllegalArgumentException("start and end are both present or both absent");
        }
        if (start != null && (start < 0 || end <= start)) {
            throw new IllegalArgumentException("a span needs 0 <= start < end");
        }
    }

    public static SourceSpan unavailable() {
        return new SourceSpan(null, null);
    }

    public boolean present() {
        return start != null;
    }

    /** Status of this span for a stored chunk text. */
    public Status statusFor(String storedChunkText) {
        if (!present()) {
            return Status.UNAVAILABLE;
        }
        return storedChunkText != null && storedChunkText.length() == end - start ? Status.RESOLVED : Status.INCONSISTENT;
    }

    /**
     * Whether two consecutive chunks of one document are consistent with the chunker's overlap rule: the next
     * chunk starts inside or right at the end of the previous one and ends after it.
     */
    public static boolean consecutive(SourceSpan previous, SourceSpan next) {
        return previous.present() && next.present() && next.start() <= previous.end() && next.start() > previous.start()
                && next.end() > previous.end();
    }
}
