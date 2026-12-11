package com.learning.rag.service;

import com.learning.rag.config.ChunkingProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.Reader;
import java.util.function.Consumer;

/**
 * Streaming chunker (Batch 2B, DEF-005, DEF-006, DEF-007; the single chunking algorithm of the service).
 *
 * <p>The text is read through a bounded buffer; only the current chunk window and the following
 * character are held, never the document. Each chunk is an exact, untrimmed slice {@code [start, end)} of
 * the input, and consecutive chunks satisfy, for every input:
 * <ul>
 *   <li><b>Overlap.</b> Chunk {@code i+1} starts exactly {@code chunkOverlap} characters before the end of
 *       chunk {@code i}, or one character earlier when that position would split a surrogate pair (the
 *       only boundary adjustment). The first chunk has no overlap.</li>
 *   <li><b>No loss, no duplication.</b> The first chunk followed by every later chunk without its overlap
 *       reproduces the input exactly ({@link Chunk#overlap()} gives the length to drop).</li>
 *   <li><b>No overlap-only chunk.</b> Every chunk ends after the end of its predecessor, so it contributes
 *       new content; in particular no trailing chunk repeats only the previous overlap.</li>
 *   <li><b>Valid UTF-16 boundaries.</b> A chunk never starts with a low surrogate that belongs to a pair,
 *       and never ends with a high surrogate that belongs to a pair.</li>
 *   <li><b>Deterministic.</b> The output depends only on the input and the settings, not on how the
 *       reader splits its reads.</li>
 * </ul>
 * Boundary choice: within {@code boundaryLookback} characters before the size limit, the chunker prefers
 * the end of a sentence ({@code . ! ?} followed by whitespace), then a line break, then any whitespace;
 * otherwise it cuts at the size limit (scripts without spaces, long tokens), moved back by one character
 * if that would split a surrogate pair. Chunks are at most {@code chunkSize} characters.
 *
 * <p><b>Token estimate.</b> {@link #estimateTokenCount(String)} is a heuristic, {@code chars / 4}; it is not
 * a tokenizer and is not exact for any model. It is stored as {@code token_count} for information only.
 */
@Service
@Slf4j
public class StreamingChunkingService {

    /** One chunk: its position, its exact text, its offsets in the input and its overlap with the previous chunk. */
    public record Chunk(int index, String text, long start, long end, int overlap) {
    }

    private final int chunkSize;
    private final int chunkOverlap;
    private final int bufferSize;
    private final int boundaryLookback;

    /** The default settings (1000 / 200 / 8192 / 100). */
    public StreamingChunkingService() {
        this(ChunkingProperties.DEFAULT_CHUNK_SIZE, ChunkingProperties.DEFAULT_CHUNK_OVERLAP,
                ChunkingProperties.DEFAULT_BUFFER_SIZE, ChunkingProperties.DEFAULT_BOUNDARY_LOOKBACK);
    }

    @Autowired
    public StreamingChunkingService(ChunkingProperties properties) {
        this(properties.getChunkSize(), properties.getChunkOverlap(), properties.getBufferSize(),
                properties.getBoundaryLookback());
    }

    public StreamingChunkingService(int chunkSize, int chunkOverlap, int bufferSize, int boundaryLookback) {
        if (chunkSize < 8 || chunkOverlap < 0 || chunkOverlap > chunkSize / 2 || bufferSize < 1
                || boundaryLookback < 0 || chunkSize - boundaryLookback <= chunkOverlap) {
            throw new IllegalArgumentException("invalid chunking settings: size=" + chunkSize + ", overlap="
                    + chunkOverlap + ", buffer=" + bufferSize + ", lookback=" + boundaryLookback);
        }
        this.chunkSize = chunkSize;
        this.chunkOverlap = chunkOverlap;
        this.bufferSize = bufferSize;
        this.boundaryLookback = boundaryLookback;
    }

    public int chunkSize() {
        return chunkSize;
    }

    public int chunkOverlap() {
        return chunkOverlap;
    }

    /** Streams the chunk texts; compatible form of {@link #stream(Reader, ChunkConsumer)}. */
    public int streamChunks(Reader reader, Consumer<String> chunkConsumer) throws IOException {
        return stream(reader, chunk -> chunkConsumer.accept(chunk.text()));
    }

    /** Receives chunks; may throw to abort chunking (the exception propagates unchanged). */
    @FunctionalInterface
    public interface ChunkConsumer {
        void accept(Chunk chunk) throws Exception;
    }

    /** Thrown when a {@link ChunkConsumer} fails; the consumer's exception is the cause. */
    public static class ChunkConsumerException extends RuntimeException {
        public ChunkConsumerException(Exception cause) {
            super(cause.getMessage(), cause);
        }
    }

    /**
     * Streams the chunks of the reader's text to the consumer, in order, and closes the reader. Returns the
     * number of chunks. Reader failures propagate as {@link IOException}; consumer failures as
     * {@link ChunkConsumerException}.
     */
    public int stream(Reader reader, ChunkConsumer consumer) throws IOException {
        try (Reader in = reader) {
            Window w = new Window(in);
            int count = 0;
            long chunkStart = 0;
            long prevEnd = -1;
            while (true) {
                w.fillTo(chunkStart + chunkSize + 1);
                long available = w.end();
                if (w.eof && available - chunkStart <= chunkSize) {
                    if (available > chunkStart && available > prevEnd) {
                        emit(consumer, w, count++, chunkStart, available, prevEnd);
                    }
                    break;
                }
                long minEnd = Math.max(chunkStart + 1, prevEnd + 1);
                long end = boundary(w, chunkStart + chunkSize, minEnd, available);
                emit(consumer, w, count++, chunkStart, end, prevEnd);
                long next = end - chunkOverlap;
                if (next > 0 && Character.isLowSurrogate(w.charAt(next)) && Character.isHighSurrogate(w.charAt(next - 1))) {
                    next--;
                }
                prevEnd = end;
                chunkStart = next;
                w.discardBefore(chunkStart);
            }
            log.debug("Streaming chunking complete: {} chunks", count);
            return count;
        }
    }

    private static void emit(ChunkConsumer consumer, Window w, int index, long start, long end, long prevEnd) {
        int overlap = prevEnd < 0 ? 0 : (int) (prevEnd - start);
        Chunk chunk = new Chunk(index, w.substring(start, end), start, end, overlap);
        try {
            consumer.accept(chunk);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new ChunkConsumerException(e);
        }
    }

    /** End of the chunk that ends at or before {@code target} and after {@code minEnd - 1}. */
    private long boundary(Window w, long target, long minEnd, long available) {
        long from = Math.max(minEnd, target - boundaryLookback);
        for (long end = target; end >= from; end--) {
            char c = w.charAt(end - 1);
            if ((c == '.' || c == '!' || c == '?') && end < available && Character.isWhitespace(w.charAt(end))) {
                return end;
            }
        }
        for (long end = target; end >= from; end--) {
            if (w.charAt(end - 1) == '\n') {
                return end;
            }
        }
        for (long end = target; end >= from; end--) {
            if (Character.isWhitespace(w.charAt(end - 1))) {
                return end;
            }
        }
        // Hard cut. chunkSize >= 8 and chunkOverlap <= chunkSize / 2 guarantee target - 1 >= minEnd, so
        // stepping back over a surrogate pair never removes the chunk's new content.
        if (Character.isHighSurrogate(w.charAt(target - 1)) && target < available && Character.isLowSurrogate(w.charAt(target))) {
            return target - 1;
        }
        return target;
    }

    /**
     * Estimated token count: {@code chars / 4}, a heuristic (not a tokenizer; not exact for Gemini or any
     * other model).
     */
    public int estimateTokenCount(String text) {
        return text.length() / 4;
    }

    /** The bounded text window: characters from absolute offset {@code start} to {@link #end()}. */
    private final class Window {
        private final Reader reader;
        private final char[] readBuffer = new char[bufferSize];
        private final StringBuilder text = new StringBuilder();
        private long start;
        private boolean eof;

        Window(Reader reader) {
            this.reader = reader;
        }

        long end() {
            return start + text.length();
        }

        void fillTo(long absolute) throws IOException {
            while (!eof && end() < absolute) {
                int n = reader.read(readBuffer, 0, readBuffer.length);
                if (n < 0) {
                    eof = true;
                } else {
                    text.append(readBuffer, 0, n);
                }
            }
        }

        char charAt(long absolute) {
            return text.charAt((int) (absolute - start));
        }

        String substring(long from, long to) {
            return text.substring((int) (from - start), (int) (to - start));
        }

        void discardBefore(long absolute) {
            text.delete(0, (int) (absolute - start));
            start = absolute;
        }
    }
}
