package com.learning.rag.service;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * The canonical form of extracted document text (Batch 2B: DEF-009, DEF-010, DEF-020, HD-05). Ingestion
 * hashes, chunks and stores this form, so identical content has one hash whatever the file name, and the
 * chunks reconstruct exactly this text.
 *
 * <p>Rules, applied while streaming (constant memory):
 * <ol>
 *   <li>every U+FEFF (byte-order mark / zero-width no-break space) is removed, so extracted text never
 *       starts with a BOM (DEF-020);</li>
 *   <li>U+0000 is removed (PostgreSQL {@code text} cannot store it);</li>
 *   <li>line endings CRLF and CR become LF;</li>
 *   <li>an unpaired surrogate becomes U+FFFD, so the text is valid UTF-16 and encodes to UTF-8
 *       losslessly;</li>
 *   <li>leading and trailing whitespace of the document is removed;</li>
 *   <li>a run of whitespace longer than {@value #MAX_WHITESPACE_RUN} characters is shortened to its first
 *       {@value #MAX_WHITESPACE_RUN} characters (so a chunk never consists of whitespace only).</li>
 * </ol>
 * Nothing else is changed (no Unicode normalization, no case folding). The content hash is the SHA-256 of
 * the UTF-8 encoding of the canonical text, in lower-case hex. A document whose canonical text is empty has
 * no extractable text ({@code NO_EXTRACTABLE_TEXT}).
 */
public final class CanonicalText {

    /** Longest whitespace run kept in canonical text. */
    public static final int MAX_WHITESPACE_RUN = 100;

    private CanonicalText() {
    }

    /** Wraps a reader so that it yields the canonical form of its text. Closing it closes the source. */
    public static Reader reader(Reader source) {
        return new CanonicalReader(source);
    }

    /** Hash and length of a canonical text. */
    public record Digest(String sha256, long length) {
        public boolean empty() {
            return length == 0;
        }
    }

    /** Reads the canonical form of {@code source} to the end (and closes it), returning its SHA-256 and length. */
    public static Digest digest(Reader source) throws IOException {
        try (DigestingReader in = digesting(source)) {
            char[] buffer = new char[8192];
            while (in.read(buffer) >= 0) {
                // the digesting reader hashes what passes through
            }
            return in.digest();
        }
    }

    /**
     * Wraps a reader so that it yields the canonical form of its text and, at the same time, computes the
     * same SHA-256 and length as {@link #digest(Reader)} over exactly the characters it returned (REV-B2B-02).
     * Constant memory. Closing it closes the source.
     */
    public static DigestingReader digesting(Reader source) {
        return new DigestingReader(reader(source));
    }

    /**
     * A canonical reader that hashes every character it returns. {@link #digest()} is available once the
     * end of the text has been read; before that the digest of the full text is unknown and
     * {@link #digest()} throws, so a consumer that stopped early can never be mistaken for one that saw
     * the whole text.
     */
    public static final class DigestingReader extends Reader {
        private final Reader canonical;
        private final MessageDigest sha;
        private final Writer utf8;
        private long length;
        private boolean endReached;
        private Digest result;

        private DigestingReader(Reader canonical) {
            this.canonical = canonical;
            try {
                this.sha = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
            this.utf8 = new OutputStreamWriter(new DigestOutputStream(OutputStream.nullOutputStream(), sha),
                    StandardCharsets.UTF_8);
        }

        @Override
        public int read(char[] cbuf, int off, int len) throws IOException {
            if (endReached) {
                return -1;
            }
            int n = canonical.read(cbuf, off, len);
            if (n < 0) {
                endReached = true;
                return -1;
            }
            utf8.write(cbuf, off, n);
            length += n;
            return n;
        }

        /** Whether the end of the canonical text has been read. */
        public boolean endReached() {
            return endReached;
        }

        /** Reads and hashes whatever the consumer left unread, up to the end of the text. */
        public void drain() throws IOException {
            char[] buffer = new char[8192];
            while (read(buffer) >= 0) {
                // hashed by read
            }
        }

        /** SHA-256 and length of the whole canonical text; only after the end has been read. */
        public Digest digest() throws IOException {
            if (!endReached) {
                throw new IllegalStateException("the end of the canonical text has not been read");
            }
            if (result == null) {
                utf8.flush();
                result = new Digest(HexFormat.of().formatHex(sha.digest()), length);
            }
            return result;
        }

        @Override
        public void close() throws IOException {
            canonical.close();
        }
    }

    /** Canonical form of a string (tests and small inputs). */
    public static String of(String text) {
        try (Reader in = reader(new java.io.StringReader(text))) {
            StringBuilder sb = new StringBuilder(text.length());
            char[] buffer = new char[4096];
            int n;
            while ((n = in.read(buffer)) >= 0) {
                sb.append(buffer, 0, n);
            }
            return sb.toString();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class CanonicalReader extends Reader {
        private final Reader source;
        private final char[] in = new char[8192];
        private int inPos;
        private int inLen;
        private boolean sourceEof;
        /** Pending input character pushed back (after a CR or a high surrogate look-ahead). */
        private int pushedBack = -1;
        /** Whitespace seen but not yet emitted (trailing whitespace is only known at the end). */
        private final StringBuilder pendingWhitespace = new StringBuilder();
        private boolean emittedAny;
        /** Output not yet returned to the caller. */
        private final StringBuilder out = new StringBuilder();
        private int outPos;

        CanonicalReader(Reader source) {
            this.source = source;
        }

        private int next() throws IOException {
            if (pushedBack >= 0) {
                int c = pushedBack;
                pushedBack = -1;
                return c;
            }
            if (inPos == inLen) {
                if (sourceEof) {
                    return -1;
                }
                inLen = source.read(in, 0, in.length);
                inPos = 0;
                if (inLen <= 0) {
                    inLen = 0;
                    sourceEof = true;
                    return -1;
                }
            }
            return in[inPos++];
        }

        /** Produces at least one output character, or returns false at the end of the text. */
        private boolean produce() throws IOException {
            while (true) {
                int c = next();
                if (c < 0) {
                    return false; // pending whitespace is trailing: dropped
                }
                if (c == '\uFEFF' || c == 0) {
                    continue;
                }
                if (c == '\r') {
                    int following = next();
                    if (following >= 0 && following != '\n') {
                        pushedBack = following;
                    }
                    c = '\n';
                }
                if (Character.isHighSurrogate((char) c)) {
                    int following = next();
                    if (following >= 0 && Character.isLowSurrogate((char) following)) {
                        flushWhitespace();
                        out.append((char) c).append((char) following);
                        emittedAny = true;
                        return true;
                    }
                    if (following >= 0) {
                        pushedBack = following;
                    }
                    c = '\uFFFD';
                } else if (Character.isLowSurrogate((char) c)) {
                    c = '\uFFFD';
                }
                if (Character.isWhitespace((char) c) || Character.isSpaceChar((char) c)) {
                    if (emittedAny && pendingWhitespace.length() < MAX_WHITESPACE_RUN) {
                        pendingWhitespace.append((char) c);
                    }
                    continue;
                }
                flushWhitespace();
                out.append((char) c);
                emittedAny = true;
                return true;
            }
        }

        private void flushWhitespace() {
            if (!pendingWhitespace.isEmpty()) {
                out.append(pendingWhitespace);
                pendingWhitespace.setLength(0);
            }
        }

        @Override
        public int read(char[] cbuf, int off, int len) throws IOException {
            if (len == 0) {
                return 0;
            }
            if (outPos == out.length()) {
                out.setLength(0);
                outPos = 0;
                while (out.length() < len && produce()) {
                    // fill up to the requested length
                }
                if (out.isEmpty()) {
                    return -1;
                }
            }
            int n = Math.min(len, out.length() - outPos);
            out.getChars(outPos, outPos + n, cbuf, off);
            outPos += n;
            return n;
        }

        @Override
        public void close() throws IOException {
            source.close();
        }
    }
}
