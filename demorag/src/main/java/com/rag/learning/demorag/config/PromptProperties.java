package com.rag.learning.demorag.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * Prompt assembly settings (Batch 2B, DEF-015, DEF-016, AC-M1.3-04), validated at startup. Replaces the
 * former {@code rag.retrieval.max-context-length} (characters, Enhanced only) with one token budget used by
 * both strategies.
 */
@Data
@Component
@Validated
@ConfigurationProperties(prefix = "rag.prompt")
public class PromptProperties {

    /**
     * Maximum estimated tokens of the context section (chunk text and source headers). Tokens are
     * estimated as {@code ceil(chars / 4)}, the same heuristic the ingestion service stores; it is not a
     * model tokenizer (tokenizer-aware sizing is M6.2).
     */
    @Min(64)
    @Max(200_000)
    private int maxContextTokens = 2000;

    /**
     * End-to-end prompt budget in estimated tokens (REV-B2B-04): system instructions, the user query, the
     * evidence (headers, delimiters and text) and the answer allocation together never exceed it. The
     * evidence gets what is left, at most {@link #maxContextTokens}.
     */
    @Min(256)
    @Max(2_000_000)
    private int maxPromptTokens = 8192;

    /**
     * Estimated tokens reserved for the model's answer inside {@link #maxPromptTokens}. It is a budget
     * reservation only: it is not sent to the provider as an output limit.
     */
    @Min(1)
    @Max(1_000_000)
    private int answerTokens = 1024;

    @AssertTrue(message = "rag.prompt.answer-tokens must be smaller than rag.prompt.max-prompt-tokens")
    public boolean isAnswerAllocationWithinPromptBudget() {
        return answerTokens < maxPromptTokens;
    }
}
