package com.learning.rag.service;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Property and fuzz tests of the chunking contract (Batch 2B: DEF-005, DEF-006, DEF-007, TEST-002;
 * AC-M1.2-01/02). Seeded {@link SplittableRandom} generators, so every failure is reproducible from the
 * printed seed and case number. For every generated input and setting:
 * <ol>
 *   <li>exact overlap: chunk {@code i+1} starts with the last {@code overlap} characters of chunk {@code i}
 *       (overlap is the configured value, or one more when that avoids splitting a surrogate pair);</li>
 *   <li>no loss, no duplication: first chunk plus every later chunk without its overlap equals the input;</li>
 *   <li>no overlap-only chunk: every chunk adds at least one new character;</li>
 *   <li>bounded size: no chunk exceeds {@code chunkSize};</li>
 *   <li>surrogate safety: no chunk starts with a paired low surrogate or ends with a paired high surrogate;</li>
 *   <li>determinism: the same chunks whatever the reader's read sizes.</li>
 * </ol>
 */
class StreamingChunkingPropertyTest {

    static final long SEED = 0x2B_C0DE_2026L;
    static final int FUZZ_CASES = 10_000;

    /** Code points mixing ASCII, punctuation, whitespace kinds, Latin-1, CJK and supplementary characters. */
    private static final int[] ALPHABET = {
        'a', 'b', 'Z', '0', ' ', ' ', ' ', '\n', '\t', '.', '!', '?', ',', '-',
        0x00E9, 0x00FC, 0x00A0, 0x2014, 0x3000, 0x4E2D, 0x6587, 0x0645, 0x05D0, 0x0939,
        0x1F600, 0x1F680, 0x1D11E, 0x20000, 0x10FFFF
    };

    static String randomText(SplittableRandom r, int maxLength) {
        int target = r.nextInt(maxLength + 1);
        StringBuilder sb = new StringBuilder(target + 2);
        int mode = r.nextInt(4);
        while (sb.length() < target) {
            int cp = switch (mode) {
                case 0 -> ALPHABET[r.nextInt(ALPHABET.length)];
                case 1 -> r.nextInt(8) == 0 ? ' ' : 'x';                       // long words
                case 2 -> r.nextBoolean() ? 0x1F600 + r.nextInt(64) : 0x4E00 + r.nextInt(500); // no spaces
                default -> r.nextInt(16) == 0 ? (r.nextBoolean() ? '.' : '\n')
                        : r.nextInt(0x20, 0x2FFF + 1);
            };
            if (Character.isSurrogate((char) cp) && cp < 0x10000) {
                cp = 'q';
            }
            sb.appendCodePoint(cp);
        }
        return sb.toString();
    }

    /** A reader that returns between 1 and {@code maxRead} characters per call. */
    static Reader jittery(String text, SplittableRandom r, int maxRead) {
        return new Reader() {
            int pos;

            @Override
            public int read(char[] cbuf, int off, int len) {
                if (pos >= text.length()) {
                    return -1;
                }
                int n = Math.min(Math.min(len, 1 + r.nextInt(maxRead)), text.length() - pos);
                text.getChars(pos, pos + n, cbuf, off);
                pos += n;
                return n;
            }

            @Override
            public void close() {
            }
        };
    }

    static List<StreamingChunkingService.Chunk> chunks(StreamingChunkingService s, Reader reader) throws IOException {
        List<StreamingChunkingService.Chunk> out = new ArrayList<>();
        int count = s.stream(reader, out::add);
        assertThat(count).isEqualTo(out.size());
        return out;
    }

    static void assertContract(String text, List<StreamingChunkingService.Chunk> chunks, int size, int overlap, String where) {
        if (text.isEmpty()) {
            assertThat(chunks).as(where).isEmpty();
            return;
        }
        assertThat(chunks).as(where).isNotEmpty();
        StringBuilder rebuilt = new StringBuilder();
        long prevEnd = 0;
        for (int i = 0; i < chunks.size(); i++) {
            StreamingChunkingService.Chunk c = chunks.get(i);
            String t = c.text();
            assertThat(c.index()).as(where).isEqualTo(i);
            assertThat(t.length()).as(where + " chunk " + i + " size").isBetween(1, size);
            assertThat(t).as(where + " exact slice").isEqualTo(text.substring((int) c.start(), (int) c.end()));
            if (i == 0) {
                assertThat(c.start()).isZero();
                assertThat(c.overlap()).isZero();
                rebuilt.append(t);
            } else {
                String prev = chunks.get(i - 1).text();
                assertThat(c.overlap()).as(where + " overlap " + i).isIn(overlap, overlap + 1);
                if (c.overlap() == overlap + 1) {
                    assertThat(Character.isLowSurrogate(text.charAt((int) c.start() + 1))).as(where).isTrue();
                }
                assertThat(c.start()).isEqualTo(prevEnd - c.overlap());
                assertThat(t).as(where + " overlap text " + i).startsWith(prev.substring(prev.length() - c.overlap()));
                assertThat(c.end()).as(where + " no overlap-only chunk " + i).isGreaterThan(prevEnd);
                rebuilt.append(t, c.overlap(), t.length());
            }
            assertThat(!t.isEmpty() && Character.isLowSurrogate(t.charAt(0)) && c.start() > 0
                    && Character.isHighSurrogate(text.charAt((int) c.start() - 1))).as(where + " split pair at start").isFalse();
            assertThat(Character.isHighSurrogate(t.charAt(t.length() - 1)) && c.end() < text.length()
                    && Character.isLowSurrogate(text.charAt((int) c.end()))).as(where + " split pair at end").isFalse();
            prevEnd = c.end();
        }
        assertThat(prevEnd).as(where + " covers the input").isEqualTo(text.length());
        assertThat(rebuilt.toString()).as(where + " reconstruction").isEqualTo(text);
    }

    @Test
    void tenThousandRandomUnicodeInputsSatisfyTheContract() throws IOException {
        SplittableRandom r = new SplittableRandom(SEED);
        int multiChunk = 0;
        long checkedChunks = 0;
        long checkedChars = 0;
        for (int i = 0; i < FUZZ_CASES; i++) {
            int size = 8 + r.nextInt(200);
            int overlap = r.nextInt(size / 2 + 1);
            int lookback = r.nextInt(Math.max(1, size - overlap));
            int buffer = 1 + r.nextInt(64);
            StreamingChunkingService s = new StreamingChunkingService(size, overlap, buffer, lookback);
            String text = randomText(r, 3 * size + 50);
            String where = "seed=" + SEED + " case=" + i + " size=" + size + " overlap=" + overlap + " lookback=" + lookback;
            List<StreamingChunkingService.Chunk> whole = chunks(s, new StringReader(text));
            assertContract(text, whole, size, overlap, where);
            List<StreamingChunkingService.Chunk> jitter = chunks(s, jittery(text, r.split(), 1 + r.nextInt(32)));
            assertThat(jitter).as(where + " determinism").isEqualTo(whole);
            if (whole.size() > 1) {
                multiChunk++;
            }
            checkedChunks += whole.size();
            checkedChars += text.length();
        }
        System.out.printf("[chunk-fuzz] seed=%d cases=%d multiChunkCases=%d chunks=%d chars=%d%n",
                SEED, FUZZ_CASES, multiChunk, checkedChunks, checkedChars);
        assertThat(checkedChunks).isGreaterThan(FUZZ_CASES);
        assertThat(multiChunk).as("the fuzz corpus exercises multi-chunk inputs").isGreaterThan(FUZZ_CASES / 2);
    }

    @Test
    void canonicalTextOfRandomInputsSatisfiesTheContractWithDefaultSettings() throws IOException {
        SplittableRandom r = new SplittableRandom(SEED + 1);
        StreamingChunkingService s = new StreamingChunkingService();
        for (int i = 0; i < 300; i++) {
            String canonical = CanonicalText.of(randomText(r, 6000));
            assertContract(canonical, chunks(s, new StringReader(canonical)), 1000, 200, "default case " + i);
        }
    }

    @Test
    void overlapZeroGivesADisjointPartition() throws IOException {
        StreamingChunkingService s = new StreamingChunkingService(50, 0, 7, 10);
        String text = "Sentence one. Sentence two is longer! Third? ".repeat(20);
        List<StreamingChunkingService.Chunk> chunks = chunks(s, new StringReader(text));
        assertContract(text, chunks, 50, 0, "overlap 0");
        assertThat(String.join("", chunks.stream().map(StreamingChunkingService.Chunk::text).toList())).isEqualTo(text);
    }

    @Test
    void inputsAtAndAroundTheSizeLimitHaveNoOverlapOnlyTrailingChunk() throws IOException {
        StreamingChunkingService s = new StreamingChunkingService();
        for (int length : new int[] {1, 999, 1000, 1001, 1199, 1200, 1201, 1799, 1800, 1801, 2000}) {
            String text = "x".repeat(length);
            List<StreamingChunkingService.Chunk> chunks = chunks(s, new StringReader(text));
            assertContract(text, chunks, 1000, 200, "length " + length);
            assertThat(chunks).hasSize(length <= 1000 ? 1 : (length <= 1800 ? 2 : 3));
        }
    }

    @Test
    void whitespaceFreeTextIsCutAtTheSizeLimitWithoutSplittingSurrogatePairs() throws IOException {
        StreamingChunkingService s = new StreamingChunkingService(9, 3, 4, 2);
        String emoji = "\uD83D\uDE00".repeat(20); // every cut at an odd offset would split a pair
        List<StreamingChunkingService.Chunk> chunks = chunks(s, new StringReader(emoji));
        assertContract(emoji, chunks, 9, 3, "emoji");
        assertThat(chunks).allSatisfy(c -> assertThat(c.text().length() % 2).isZero());
        String cjk = "\u4E2D\u6587".repeat(700);
        assertContract(cjk, chunks(new StreamingChunkingService(), new StringReader(cjk)), 1000, 200, "cjk");
    }

    @Test
    void sentenceBoundariesArePreferredWithinTheLookback() throws IOException {
        StringBuilder sb = new StringBuilder();
        while (sb.length() < 950) {
            sb.append("word ");
        }
        sb.append("End of first idea. ").append("b".repeat(500));
        List<StreamingChunkingService.Chunk> chunks = chunks(new StreamingChunkingService(), new StringReader(sb.toString()));
        assertThat(chunks.get(0).text()).endsWith("End of first idea.");
    }

    @Test
    void aLargeStreamIsChunkedWithBoundedBufferingAndExactCoverage() throws IOException {
        long length = 20_000_000L; // 20 M characters, generated on the fly, never held as one string
        Reader generated = new Reader() {
            long pos;

            @Override
            public int read(char[] cbuf, int off, int len) {
                if (pos >= length) {
                    return -1;
                }
                int n = (int) Math.min(len, length - pos);
                for (int i = 0; i < n; i++) {
                    long p = pos + i;
                    cbuf[off + i] = p % 97 == 96 ? '.' : (p % 13 == 12 ? ' ' : (char) ('a' + p % 26));
                }
                pos += n;
                return n;
            }

            @Override
            public void close() {
            }
        };
        long[] state = {0, -1, 0}; // covered end, previous end, chunks
        int count = new StreamingChunkingService().stream(generated, c -> {
            assertThat(c.text().length()).isLessThanOrEqualTo(1000);
            if (state[1] >= 0) {
                assertThat(c.start()).isEqualTo(state[1] - c.overlap());
                assertThat(c.end()).isGreaterThan(state[1]);
            }
            state[1] = c.end();
            state[2]++;
        });
        assertThat(state[1]).isEqualTo(length);
        assertThat(count).isEqualTo((int) state[2]).isGreaterThan(20_000);
    }

    @Test
    void invalidSettingsAreRejected() {
        assertThatThrownBy(() -> new StreamingChunkingService(1000, 501, 8192, 100)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new StreamingChunkingService(1000, -1, 8192, 100)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new StreamingChunkingService(7, 0, 8192, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new StreamingChunkingService(1000, 200, 0, 100)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new StreamingChunkingService(300, 150, 8192, 150)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aConsumerFailureStopsChunkingAndPropagates() {
        StreamingChunkingService s = new StreamingChunkingService();
        assertThatThrownBy(() -> s.stream(new StringReader("x".repeat(5000)), c -> {
            throw new IOException("stop");
        })).isInstanceOf(StreamingChunkingService.ChunkConsumerException.class).hasCauseInstanceOf(IOException.class);
        assertThatThrownBy(() -> s.stream(new StringReader("x".repeat(5000)), c -> {
            throw new IllegalStateException("stop");
        })).isInstanceOf(IllegalStateException.class);
    }
}
