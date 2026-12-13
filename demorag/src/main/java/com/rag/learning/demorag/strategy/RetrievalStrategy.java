package com.rag.learning.demorag.strategy;

import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.service.RagAnswer;
import com.rag.learning.demorag.service.RagQuery;
import com.rag.learning.demorag.service.RagRetrieval;

import java.util.Map;

/**
 * The retrieval-strategy SPI (ADR-0005 §5, ADR-0003 §4, NFR-EXT-001). A strategy is added by declaring a bean
 * that implements this interface: {@link StrategyRegistry} versions it and {@link StrategyExecutor} runs it,
 * and neither they nor the controllers change.
 *
 * <p>The version id is {@code strategy:<name>:<sha16>} over the canonical body {@code {type, parameters,
 * embeddingProfile}}, so changing any effective parameter gives a new version.
 */
public interface RetrievalStrategy {

    /** The registry name: lower-case words joined by hyphens, 1 to 63 characters. */
    String name();

    /** The value of the v1 {@code strategyId} field (HD-06): kept stable for compatibility. */
    String legacyId();

    /** The value of the v1 {@code service} field and of the metric tag; defaults to the name. */
    default String service() {
        return name();
    }

    /** The retrieval type, for example {@code DENSE} or {@code DENSE_ADJACENT}. */
    String type();

    /**
     * The effective parameters (strings, numbers, booleans, lists and maps). They are part of the version body,
     * so they must describe everything that changes the result.
     */
    Map<String, Object> parameters();

    /** Answers within the query's access scope; failures are classified RagPipelineExceptions. */
    RagAnswer answer(RagQuery query);

    /**
     * {@link #answer(RagQuery)} with the generated text passed to {@code onToken} as it is produced (FR-CHAT-005).
     * The default passes nothing while answering; the streaming endpoint then sends the whole response as one
     * delta, so a strategy that cannot stream still works there.
     */
    default RagAnswer answer(RagQuery query, java.util.function.Consumer<String> onToken) {
        return answer(query);
    }

    /**
     * Retrieval only (ADR-0005 §7): the evidence {@link #answer} would use, without a generation call. A strategy
     * without this mode refuses with INVALID_REQUEST.
     */
    default RagRetrieval retrieve(RagQuery query) {
        throw new RagPipelineException(RagErrorCode.INVALID_REQUEST,
                "The strategy " + name() + " has no retrieval-only mode.");
    }
}
