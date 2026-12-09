package com.learning.rag.m0;

import com.learning.rag.service.ChunkingService;
import com.learning.rag.service.StreamingChunkingService;
import org.junit.jupiter.api.Test;

import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * M0 scratch-only probe (NOT part of the repository). Measures, rather than
 * asserts, the overlap actually produced between consecutive chunks by
 * StreamingChunkingService and ChunkingService.
 */
class M0ChunkingProbeTest {

    private final StreamingChunkingService streaming = new StreamingChunkingService();
    private final ChunkingService inMemory = new ChunkingService();

    static int overlap(String a, String b) {
        int max = Math.min(a.length(), b.length());
        for (int k = max; k > 0; k--) {
            if (a.regionMatches(a.length() - k, b, 0, k)) return k;
        }
        return 0;
    }

    private List<String> stream(String text) throws Exception {
        List<String> out = new ArrayList<>();
        streaming.streamChunks(new StringReader(text), out::add);
        return out;
    }

    private List<String> streamSmallReads(String text, int readSize) throws Exception {
        Reader trickle = new Reader() {
            int pos = 0;
            public int read(char[] c, int off, int len) {
                if (pos >= text.length()) return -1;
                int n = Math.min(Math.min(len, readSize), text.length() - pos);
                text.getChars(pos, pos + n, c, off);
                pos += n;
                return n;
            }
            public void close() {}
        };
        List<String> out = new ArrayList<>();
        streaming.streamChunks(trickle, out::add);
        return out;
    }

    private void report(String label, String text, List<String> chunks) {
        int zero = 0, total = chunks.size() - 1;
        StringBuilder ov = new StringBuilder();
        for (int i = 0; i + 1 < chunks.size(); i++) {
            int o = overlap(chunks.get(i), chunks.get(i + 1));
            if (o == 0) zero++;
            if (i < 25) ov.append(o).append(' ');
        }
        long duplicates = chunks.stream().distinct().count();
        int maxLen = chunks.stream().mapToInt(String::length).max().orElse(0);
        String last = chunks.isEmpty() ? "" : chunks.get(chunks.size() - 1);
        boolean lastContained = chunks.size() > 1 && chunks.get(chunks.size() - 2).endsWith(last);
        System.out.printf("M0PROBE|%s|textLen=%d|chunks=%d|pairs=%d|pairsWithZeroOverlap=%d|distinct=%d|maxChunkLen=%d|lastChunkLen=%d|lastChunkFullyContainedInPrevious=%s|overlaps(first25)=%s%n",
            label, text.length(), chunks.size(), total, zero, duplicates, maxLen, last.length(), lastContained, ov.toString().trim());
    }

    @Test
    void probe() throws Exception {
        String sentence = "Alpha beta gamma delta epsilon zeta eta theta iota kappa. ";
        String uniform60k = sentence.repeat(1000);
        report("streaming/uniform60k/8192-reads", uniform60k, stream(uniform60k));
        report("streaming/uniform60k/700-char-reads", uniform60k, streamSmallReads(uniform60k, 700));
        report("inMemory/uniform60k", uniform60k, inMemory.chunkText(uniform60k));

        // Unique tokens so substring overlap is unambiguous
        StringBuilder sb = new StringBuilder();
        for (int i = 0; sb.length() < 30000; i++) sb.append("Token").append(i).append(" is unique. ");
        String unique30k = sb.toString();
        report("streaming/unique30k", unique30k, stream(unique30k));
        report("inMemory/unique30k", unique30k, inMemory.chunkText(unique30k));

        // Exactly-sized edge case: overlap-only tail chunk
        String exact = "x".repeat(999) + ". " + "y".repeat(10);
        report("streaming/1011chars", exact, stream(exact));

        // Whitespace-only, unicode without spaces (surrogate pairs)
        report("streaming/whitespaceOnly", "   \n\n\t  ".repeat(500), stream("   \n\n\t  ".repeat(500)));
        String emoji = "😀".repeat(1500); // 3000 UTF-16 chars, no whitespace
        List<String> emojiChunks = stream(emoji);
        long brokenSurrogates = emojiChunks.stream().filter(c ->
            Character.isLowSurrogate(c.charAt(0)) || Character.isHighSurrogate(c.charAt(c.length() - 1))).count();
        System.out.printf("M0PROBE|streaming/emoji-no-whitespace|chunks=%d|chunksWithSplitSurrogatePair=%d%n", emojiChunks.size(), brokenSurrogates);
        String cjk = "数据检索增强生成系统".repeat(400);
        report("streaming/cjk-no-whitespace", cjk, stream(cjk));

        // Real synthetic corpus files from the repo (read-only)
        Path docs = Path.of(System.getProperty("m0.syntheticDocs", "."));
        if (Files.isDirectory(docs)) {
            try (var files = Files.list(docs)) {
                for (Path p : files.sorted().toList()) {
                    String t = Files.readString(p, StandardCharsets.UTF_8);
                    List<String> c = stream(t);
                    report("streaming/synthetic/" + p.getFileName(), t, c);
                    System.out.printf("M0PROBE|bomInFirstChunk/%s|%s%n", p.getFileName(), !c.isEmpty() && c.get(0).charAt(0) == '﻿');
                }
            }
        }
    }
}
