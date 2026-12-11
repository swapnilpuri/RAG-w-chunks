package com.rag.learning.demorag.service;

import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.config.PromptProperties;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * End-to-end prompt budgeting (REV-B2B-04, REV-B2B-09; DEF-016, AC-M1.3-04). One deterministic account of
 * every part of the prompt sent to the model:
 *
 * <pre>
 *   estimate(system message) + estimate(user query) + answer allocation  &lt;=  rag.prompt.max-prompt-tokens
 *   system message = instructions and delimiters of the template + evidence (headers, separators, text)
 * </pre>
 *
 * The evidence capacity is what remains, in characters, after the instructions, the query and the answer
 * allocation, and never more than {@code rag.prompt.max-context-tokens}. The {@link ContextBuilder} fills
 * it in deterministic priority order (matches by rank, then adjacent chunks). Because the estimate is
 * {@code ceil(chars / 4)} per message, a character capacity of {@code 4 x remaining tokens - instruction
 * characters} guarantees the inequality above for the rendered prompt, which is checked again after
 * rendering.
 *
 * <p>Classified outcomes, decided before any model call:
 * <ul>
 *   <li>the query alone leaves no evidence capacity, or leaves too little for the best match while an
 *       empty query would not: {@link RagErrorCode#INVALID_REQUEST} (the client can shorten the query);</li>
 *   <li>the best match's source header cannot fit even with an empty query (budget configured too small):
 *       {@link RagErrorCode#INVALID_CONFIGURATION}.</li>
 * </ul>
 *
 * <p>Estimates are the approved temporary heuristic {@code ceil(chars / 4)}, not provider tokens; the
 * provider's real token count can differ (tokenizer-aware sizing is M6.2).
 */
@Component
public class PromptAssembler {

    /** Smallest evidence capacity (tokens) the configuration must leave with an empty query. */
    static final int MIN_EVIDENCE_TOKENS = 64;

    /** The budget account of one prompt; every value is an estimate in tokens unless named chars. */
    public record Budget(int maxPromptTokens, int answerTokens, int instructionChars, int queryTokens,
                         int evidenceCapacityChars, int evidenceChars, int systemTokens) {

        /** Estimated input tokens: the system message and the user query. */
        public int inputTokens() {
            return systemTokens + queryTokens;
        }

        /** Estimated total: input plus the answer allocation; never above {@link #maxPromptTokens}. */
        public int totalTokens() {
            return inputTokens() + answerTokens;
        }
    }

    /** The rendered prompt, its system text, the context it holds and its budget account. */
    public record Assembly(Prompt prompt, String systemText, String query, ContextBuilder.Context context, Budget budget) {
    }

    private final ContextBuilder contextBuilder;
    private final PromptRenderer renderer;
    private final int maxPromptTokens;
    private final int answerTokens;

    @Autowired
    public PromptAssembler(ContextBuilder contextBuilder, PromptRenderer renderer, PromptProperties properties) {
        this(contextBuilder, renderer, properties.getMaxPromptTokens(), properties.getAnswerTokens());
    }

    PromptAssembler(ContextBuilder contextBuilder, PromptRenderer renderer, int maxPromptTokens, int answerTokens) {
        this.contextBuilder = contextBuilder;
        this.renderer = renderer;
        this.maxPromptTokens = maxPromptTokens;
        this.answerTokens = answerTokens;
        long emptyQueryCapacity = capacityChars(0);
        if (emptyQueryCapacity < 4L * MIN_EVIDENCE_TOKENS) {
            throw new IllegalStateException("rag.prompt.max-prompt-tokens (" + maxPromptTokens + ") minus rag.prompt.answer-tokens ("
                    + answerTokens + ") leaves " + Math.max(0, emptyQueryCapacity) + " characters for evidence after the "
                    + renderer.instructionChars() + " characters of instructions; at least " + 4 * MIN_EVIDENCE_TOKENS
                    + " are required");
        }
    }

    /** Evidence capacity in characters for a query of {@code queryTokens} estimated tokens. */
    private long capacityChars(int queryTokens) {
        return 4L * ((long) maxPromptTokens - answerTokens - queryTokens) - renderer.instructionChars();
    }

    /**
     * Builds the context within the remaining budget and renders the prompt, or throws a classified
     * {@link RagPipelineException} when the evidence cannot fit (no model call is made by the caller).
     */
    public Assembly assemble(String query, List<ChunkResult> matched, List<ChunkResult> adjacent) {
        int queryTokens = ContextBuilder.estimateTokens(query);
        long capacity = capacityChars(queryTokens);
        if (capacity <= 0) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST,
                    "The query is too long for the configured prompt budget.");
        }
        int boundedCapacity = (int) Math.min(capacity, contextBuilder.maxCapacityChars());
        ContextBuilder.Context context = contextBuilder.build(matched, adjacent, boundedCapacity);
        if (context.evidenceDoesNotFit()) {
            int withoutQuery = (int) Math.min(capacityChars(0), contextBuilder.maxCapacityChars());
            if (!contextBuilder.build(matched, adjacent, withoutQuery).evidenceDoesNotFit()) {
                throw new RagPipelineException(RagErrorCode.INVALID_REQUEST,
                        "The query is too long to leave room for the retrieved evidence in the configured prompt budget.");
            }
            throw new RagPipelineException(RagErrorCode.INVALID_CONFIGURATION,
                    "The configured prompt budget cannot hold the source header of the best evidence.");
        }
        String systemText = renderer.systemText(context.text());
        Budget budget = new Budget(maxPromptTokens, answerTokens, renderer.instructionChars(), queryTokens, boundedCapacity,
                context.text().length(), ContextBuilder.estimateTokens(systemText));
        if (budget.totalTokens() > maxPromptTokens || context.text().length() > boundedCapacity) {
            // Cannot happen by construction; refuse rather than send an over-budget prompt.
            throw new RagPipelineException(RagErrorCode.INTERNAL_ERROR, "The prompt exceeded its budget.");
        }
        return new Assembly(renderer.render(context.text(), query), systemText, query, context, budget);
    }
}
