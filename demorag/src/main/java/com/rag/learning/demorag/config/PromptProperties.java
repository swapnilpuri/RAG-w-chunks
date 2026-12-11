package com.rag.learning.demorag.config;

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
}
