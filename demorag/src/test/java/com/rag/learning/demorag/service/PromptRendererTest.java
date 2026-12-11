package com.rag.learning.demorag.service;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Prompt rendering (Batch 2B: DEF-018, AC-M1.3-04): byte-identical to a reviewed snapshot, no stray
 * {@code $}, and document text is inserted literally (no template syntax is interpreted).
 */
class PromptRendererTest {

    static PromptRenderer production() throws Exception {
        return new PromptRenderer(new ClassPathResource("rag/system-prompt.txt"));
    }

    static ContextBuilder.Context snapshotContext() {
        List<ChunkResult> matched = List.of(
                ContextBuilderTest.chunk("payments", 4, "Settlement runs at 18:00 UTC. Refunds post next day.", 0.12),
                ContextBuilderTest.chunk("loyalty", 0, "Points expire after 24 months.", 0.31));
        List<ChunkResult> adjacent = List.of(
                ContextBuilderTest.chunk("payments", 5, "Chargebacks follow scheme rules.", null),
                ContextBuilderTest.chunk("payments", 3, "The gateway batches card captures.", null));
        return new ContextBuilder(2000).build(matched, adjacent);
    }

    @Test
    void theRenderedPromptIsByteIdenticalToTheReviewedSnapshotAcrossRuns() throws Exception {
        byte[] expected;
        try (InputStream in = new ClassPathResource("prompt-snapshots/enhanced-system-prompt.txt").getInputStream()) {
            expected = in.readAllBytes();
        }
        for (int run = 0; run < 3; run++) {
            String system = production().systemText(snapshotContext().text());
            assertThat(system.getBytes(StandardCharsets.UTF_8)).as("run %d", run).isEqualTo(expected);
        }
    }

    @Test
    void thereIsNoStrayDollarAndTheContextFollowsItsMarkerDirectly() throws Exception {
        String system = production().systemText("CONTEXT-BODY");
        assertThat(system).doesNotContain("$").doesNotContain("\r").contains("--- CONTEXT ---\nCONTEXT-BODY\n--- END OF CONTEXT ---");
    }

    @Test
    void documentTextAndQueriesAreInsertedLiterally() throws Exception {
        String hostile = "${context} {context} <context> $1 \\u0024 {{x}}";
        Prompt prompt = production().render(hostile, "What about {context} and $HOME?");
        List<Message> messages = prompt.getInstructions();
        assertThat(messages).hasSize(2);
        assertThat(messages.get(0).getText()).contains(hostile);
        assertThat(messages.get(1).getText()).isEqualTo("What about {context} and $HOME?");
    }

    @Test
    void aTemplateWithoutExactlyOnePlaceholderIsRejected() {
        assertThatThrownBy(() -> new PromptRenderer("no placeholder")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new PromptRenderer("{context} twice {context}")).isInstanceOf(IllegalStateException.class);
        assertThat(new PromptRenderer("a\r\n{context}\rb").systemText("X")).isEqualTo("a\nX\nb");
    }
}
