package com.rag.learning.demorag.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The shared context builder (Batch 2B: DEF-015, DEF-016, AC-M1.3-03, AC-M1.3-04): matches first in rank
 * order, adjacent chunks only after every match, never above the token budget, deterministic.
 */
class ContextBuilderTest {

    static ChunkResult chunk(String doc, int index, String content, Double distance) {
        ChunkResult c = new ChunkResult();
        c.setId(doc + "-" + index);
        c.setDocumentId(doc);
        c.setFilename(doc + ".md");
        c.setFileType("md");
        c.setChunkIndex(index);
        c.setContent(content);
        c.setDistance(distance);
        return c;
    }

    @Test
    void allMatchesComeFirstInRankOrderThenAdjacentChunks() {
        List<ChunkResult> matched = List.of(chunk("b", 5, "B5 best", 0.1), chunk("a", 2, "A2 second", 0.2),
                chunk("b", 9, "B9 third", 0.3));
        List<ChunkResult> adjacent = List.of(chunk("a", 3, "A3", null), chunk("a", 1, "A1", null),
                chunk("b", 4, "B4", null), chunk("b", 6, "B6", null), chunk("b", 10, "B10", null));

        ContextBuilder.Context context = new ContextBuilder(2000).build(matched, adjacent);

        assertThat(context.items()).extracting(i -> i.kind() + ":" + i.chunk().getId()).containsExactly(
                "MATCH:b-5", "MATCH:a-2", "MATCH:b-9", "ADJACENT:b-4", "ADJACENT:b-6", "ADJACENT:b-10",
                "ADJACENT:a-1", "ADJACENT:a-3");
        assertThat(context.items()).extracting(ContextBuilder.Item::position).containsExactly(1, 2, 3, 4, 5, 6, 7, 8);
        assertThat(context.items()).extracting(ContextBuilder.Item::rank).containsExactly(1, 2, 3, null, null, null, null, null);
        assertThat(context.text()).startsWith("[1] Source: b.md (chunk 5, match 1)\nB5 best\n\n[2] Source: a.md (chunk 2, match 2)\n");
        assertThat(context.text()).contains("[4] Source: b.md (chunk 4, adjacent)\nB4");
        assertThat(context.omittedMatches()).isZero();
        assertThat(context.omittedAdjacent()).isZero();
    }

    @Test
    void adjacentChunksNeverDisplaceMatchesUnderATightBudget() {
        String body = "x".repeat(380); // ~100 tokens per block with its header
        List<ChunkResult> matched = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            matched.add(chunk("d" + i, 1, body, 0.1 * i));
        }
        List<ChunkResult> adjacent = List.of(chunk("d0", 0, "short neighbour", null), chunk("d0", 2, "short", null));

        ContextBuilder.Context context = new ContextBuilder(320).build(matched, adjacent);

        assertThat(context.items()).allMatch(i -> i.kind() == ContextBuilder.Kind.MATCH);
        assertThat(context.items()).extracting(ContextBuilder.Item::rank).containsExactly(1, 2, 3);
        assertThat(context.omittedMatches()).isEqualTo(2);
        assertThat(context.omittedAdjacent()).isEqualTo(2);
        assertThat(context.estimatedTokens()).isLessThanOrEqualTo(320);
    }

    @Test
    void theBudgetIsNeverExceededAndTheBestMatchIsTruncatedWhenItAloneIsTooLarge() {
        ChunkResult huge = chunk("big", 0, "\uD83D\uDE00".repeat(2000), 0.0);
        ContextBuilder.Context context = new ContextBuilder(100).build(List.of(huge, chunk("s", 0, "small", 0.1)), List.of());
        assertThat(context.truncated()).isTrue();
        assertThat(context.items()).hasSize(1);
        assertThat(context.estimatedTokens()).isLessThanOrEqualTo(100);
        assertThat(context.text()).endsWith(ContextBuilder.TRUNCATION_MARK);
        String content = context.text().substring(context.text().indexOf('\n') + 1);
        assertThat(Character.isHighSurrogate(content.charAt(content.length() - ContextBuilder.TRUNCATION_MARK.length() - 1))).isFalse();
    }

    @Test
    void randomInputsRespectTheBudgetAndOrderAndAreDeterministic() {
        SplittableRandom r = new SplittableRandom(2026);
        for (int n = 0; n < 2000; n++) {
            int budget = 64 + r.nextInt(1500);
            List<ChunkResult> matched = new ArrayList<>();
            List<ChunkResult> adjacent = new ArrayList<>();
            int matches = 1 + r.nextInt(6);
            java.util.Set<String> used = new java.util.HashSet<>();
            for (int i = 0; i < matches; i++) {
                String doc;
                int index;
                do { // (document, chunk index) is unique in the database; the generator respects that
                    doc = "doc" + r.nextInt(3);
                    index = r.nextInt(20) * 3 + 1;
                } while (!used.add(doc + "#" + index));
                matched.add(chunk(doc, index, "m".repeat(1 + r.nextInt(900)), i * 0.01));
                adjacent.add(chunk(doc, index - 1, "p".repeat(1 + r.nextInt(900)), null));
                adjacent.add(chunk(doc, index + 1, "n".repeat(1 + r.nextInt(900)), null));
            }
            ContextBuilder builder = new ContextBuilder(budget);
            ContextBuilder.Context first = builder.build(matched, adjacent);
            List<ChunkResult> shuffled = new ArrayList<>(adjacent);
            Collections.shuffle(shuffled, new java.util.Random(n));
            ContextBuilder.Context second = builder.build(matched, shuffled);

            assertThat(first.estimatedTokens()).as("case %d", n).isLessThanOrEqualTo(budget);
            assertThat(second.text()).as("deterministic, case %d", n).isEqualTo(first.text());
            boolean seenAdjacent = false;
            int expectedRank = 1;
            for (ContextBuilder.Item item : first.items()) {
                if (item.kind() == ContextBuilder.Kind.ADJACENT) {
                    seenAdjacent = true;
                } else {
                    assertThat(seenAdjacent).as("no match after an adjacent chunk, case %d", n).isFalse();
                    assertThat(item.rank()).isEqualTo(expectedRank++);
                }
            }
            if (seenAdjacent) {
                assertThat(first.omittedMatches()).isZero();
            }
        }
    }

    @Test
    void emptyEvidenceGivesAnEmptyContext() {
        ContextBuilder.Context context = new ContextBuilder(100).build(List.of(), List.of(chunk("a", 1, "x", null)));
        assertThat(context.text()).isEmpty();
        assertThat(context.items()).isEmpty();
    }
}
