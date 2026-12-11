package com.rag.learning.demorag.service;

import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * End-to-end prompt budgeting (REV-B2B-04, REV-B2B-09; DEF-016, AC-M1.3-04): instructions, query, evidence
 * headers, separators and text and the answer allocation never exceed the prompt budget; evidence keeps its
 * deterministic priority; evidence that cannot fit is a classified outcome. Estimates are ceil(chars / 4).
 */
class PromptAssemblerTest {

    static PromptAssembler assembler(int maxContextTokens, int maxPromptTokens, int answerTokens) throws Exception {
        return new PromptAssembler(new ContextBuilder(maxContextTokens), PromptRendererTest.production(), maxPromptTokens,
                answerTokens);
    }

    static RagErrorCode code(Runnable r) {
        try {
            r.run();
        } catch (RagPipelineException e) {
            return e.code();
        }
        throw new AssertionError("expected a classified outcome");
    }

    @Test
    void theFullPromptIsReconstructedDeterministicallyAndAccountedPartByPart() throws Exception {
        PromptAssembler assembler = assembler(2000, 8192, 1024);
        PromptRenderer renderer = PromptRendererTest.production();
        ContextBuilder.Context expectedContext = PromptRendererTest.snapshotContext();
        List<ChunkResult> matched = expectedContext.items().stream()
                .filter(i -> i.kind() == ContextBuilder.Kind.MATCH).map(ContextBuilder.Item::chunk).toList();
        List<ChunkResult> adjacent = expectedContext.items().stream()
                .filter(i -> i.kind() == ContextBuilder.Kind.ADJACENT).map(ContextBuilder.Item::chunk).toList();

        PromptAssembler.Assembly first = assembler.assemble("When does settlement run?", matched, adjacent);
        PromptAssembler.Assembly second = assembler.assemble("When does settlement run?", matched, adjacent);

        assertThat(first.systemText()).isEqualTo(renderer.systemText(expectedContext.text()));
        assertThat(first.prompt().getContents()).isEqualTo(second.prompt().getContents());
        assertThat(first.prompt().getInstructions().get(0).getText()).isEqualTo(first.systemText());
        assertThat(first.prompt().getInstructions().get(1).getText()).isEqualTo("When does settlement run?");
        PromptAssembler.Budget b = first.budget();
        assertThat(b.instructionChars()).isEqualTo(renderer.instructionChars());
        assertThat(b.evidenceChars()).isEqualTo(expectedContext.text().length());
        assertThat(b.systemTokens()).isEqualTo(ContextBuilder.estimateTokens(first.systemText()));
        assertThat(b.queryTokens()).isEqualTo(ContextBuilder.estimateTokens("When does settlement run?"));
        assertThat(b.totalTokens()).isEqualTo(b.systemTokens() + b.queryTokens() + 1024).isLessThanOrEqualTo(8192);
        assertThat(b.instructionChars() + b.evidenceChars()).isEqualTo(first.systemText().length());
    }

    @Test
    void longQueriesShrinkTheEvidenceButNeverTheBudgetAndKeepThePriorityOrder() throws Exception {
        List<ChunkResult> matched = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            matched.add(ContextBuilderTest.chunk("d" + i, i, ("m" + i + " ").repeat(150), 0.1 * i));
        }
        List<ChunkResult> adjacent = List.of(ContextBuilderTest.chunk("d0", 1, "neighbour ".repeat(40), null));
        PromptAssembler assembler = assembler(2000, 1500, 200);
        int previousItems = Integer.MAX_VALUE;
        for (int queryChars = 1; queryChars <= 4000; queryChars += 333) {
            String query = "x".repeat(queryChars);
            PromptAssembler.Assembly a;
            try {
                a = assembler.assemble(query, matched, adjacent);
            } catch (RagPipelineException e) {
                assertThat(e.code()).isEqualTo(RagErrorCode.INVALID_REQUEST);
                continue;
            }
            assertThat(a.budget().totalTokens()).as("query of %d chars", queryChars).isLessThanOrEqualTo(1500);
            assertThat(a.context().items().size()).isLessThanOrEqualTo(previousItems);
            previousItems = a.context().items().size();
            int rank = 1;
            for (ContextBuilder.Item item : a.context().items()) {
                if (item.kind() == ContextBuilder.Kind.MATCH) {
                    assertThat(item.rank()).isEqualTo(rank++);
                }
            }
        }
    }

    @Test
    void noRemainingBudgetIsAnInvalidRequestBeforeAnyContextIsBuilt() throws Exception {
        PromptAssembler assembler = assembler(2000, 1000, 100);
        List<ChunkResult> matched = List.of(ContextBuilderTest.chunk("a", 1, "alpha", 0.1));
        assertThat(code(() -> assembler.assemble("q".repeat(3600), matched, List.of()))).isEqualTo(RagErrorCode.INVALID_REQUEST);
        // Just enough room for the instructions and the query, none for evidence.
        int instructionChars = PromptRendererTest.production().instructionChars();
        int queryTokens = 1000 - 100 - (instructionChars + 3) / 4;
        assertThat(code(() -> assembler.assemble("q".repeat(4 * queryTokens), matched, List.of())))
                .isEqualTo(RagErrorCode.INVALID_REQUEST);
    }

    @Test
    void oversizedEvidenceIsTruncatedToTheRemainingCapacity() throws Exception {
        PromptAssembler assembler = assembler(2000, 1000, 100);
        ChunkResult huge = ContextBuilderTest.chunk("big", 0, "\uD83D\uDE00".repeat(5000), 0.0);
        PromptAssembler.Assembly a = assembler.assemble("short question", List.of(huge), List.of());
        assertThat(a.context().truncated()).isTrue();
        assertThat(a.budget().totalTokens()).isLessThanOrEqualTo(1000);
        assertThat(a.budget().evidenceChars()).isLessThanOrEqualTo(a.budget().evidenceCapacityChars());
    }

    @Test
    void evidenceWhoseHeaderCannotFitEvenWithoutAQueryIsAConfigurationError() throws Exception {
        // A context budget of 40 tokens (160 characters; below the configurable minimum, possible only here).
        PromptAssembler assembler = assembler(40, 8192, 1024);
        // The header alone is 161 characters: 120 filename characters and the largest chunk index.
        ChunkResult longName = ContextBuilderTest.chunk("x", Integer.MAX_VALUE, "text", 0.1);
        longName.setFilename("\u00E9".repeat(500));
        assertThat(code(() -> assembler.assemble("q", List.of(longName), List.of()))).isEqualTo(RagErrorCode.INVALID_CONFIGURATION);
    }

    @Test
    void aBudgetWithoutRoomForEvidenceIsRefusedAtStartup() {
        assertThatThrownBy(() -> assembler(2000, 300, 200)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("rag.prompt.max-prompt-tokens");
    }

    @Test
    void randomBudgetsAndQueriesNeverExceedTheBudget() throws Exception {
        SplittableRandom r = new SplittableRandom(4);
        int answered = 0;
        for (int n = 0; n < 1500; n++) {
            int maxPrompt = 400 + r.nextInt(4000);
            int answer = 1 + r.nextInt(maxPrompt / 3);
            PromptAssembler assembler;
            try {
                assembler = assembler(64 + r.nextInt(3000), maxPrompt, answer);
            } catch (IllegalStateException tooSmall) {
                continue;
            }
            List<ChunkResult> matched = new ArrayList<>();
            List<ChunkResult> adjacent = new ArrayList<>();
            for (int i = 0; i < 1 + r.nextInt(5); i++) {
                ChunkResult c = ContextBuilderTest.chunk("d" + i, 3 * i + 1, "w\u00FC\uD83D\uDE00".repeat(1 + r.nextInt(500)), 0.01 * i);
                c.setFilename("\u6587\u4EF6-" + "n".repeat(r.nextInt(500)) + ".md");
                matched.add(c);
                adjacent.add(ContextBuilderTest.chunk("d" + i, 3 * i, "p".repeat(1 + r.nextInt(600)), null));
            }
            String query = "q".repeat(1 + r.nextInt(4000));
            try {
                PromptAssembler.Assembly a = assembler.assemble(query, matched, adjacent);
                assertThat(a.budget().totalTokens()).as("case %d", n).isLessThanOrEqualTo(maxPrompt);
                assertThat(ContextBuilder.estimateTokens(a.systemText()) + ContextBuilder.estimateTokens(query) + answer)
                        .isLessThanOrEqualTo(maxPrompt);
                assertThat(assembler.assemble(query, matched, adjacent).systemText()).isEqualTo(a.systemText());
                answered++;
            } catch (RagPipelineException e) {
                assertThat(e.code()).as("case %d", n).isIn(RagErrorCode.INVALID_REQUEST, RagErrorCode.INVALID_CONFIGURATION);
            }
        }
        assertThat(answered).isGreaterThan(500);
    }
}
