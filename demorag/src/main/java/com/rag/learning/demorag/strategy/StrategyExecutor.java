package com.rag.learning.demorag.strategy;

import com.rag.learning.demorag.service.RagAnswer;
import com.rag.learning.demorag.service.RagQuery;
import org.springframework.stereotype.Service;

/**
 * The one execution path (ADR-0005 §5): the v1 API, its {@code strategy} field and later the streaming
 * endpoint and the baseline runner run a strategy through here by name or version id, so the same version
 * behaves the same everywhere (FR-RET-020). It knows no concrete strategy (NFR-EXT-001).
 */
@Service
public class StrategyExecutor {

    /** An answer and the strategy version that produced it. */
    public record Execution(StrategyRegistry.Entry strategy, RagAnswer answer) {
    }

    private final StrategyRegistry registry;

    public StrategyExecutor(StrategyRegistry registry) {
        this.registry = registry;
    }

    /** Resolves first (an unknown strategy fails before any provider call), then answers. */
    public StrategyRegistry.Entry resolve(String nameOrId) {
        return registry.resolve(nameOrId);
    }

    public Execution execute(StrategyRegistry.Entry strategy, RagQuery query) {
        return new Execution(strategy, strategy.strategy().answer(query));
    }

    /** Answers, passing generated text deltas to {@code onToken} as they arrive (the streaming endpoint). */
    public Execution execute(StrategyRegistry.Entry strategy, RagQuery query, java.util.function.Consumer<String> onToken) {
        return new Execution(strategy, strategy.strategy().answer(query, onToken));
    }

    /** Retrieval only (ADR-0005 §7): no generation call. */
    public com.rag.learning.demorag.service.RagRetrieval retrieve(StrategyRegistry.Entry strategy, RagQuery query) {
        return strategy.strategy().retrieve(query);
    }

    public Execution execute(String nameOrId, RagQuery query) {
        return execute(resolve(nameOrId), query);
    }
}
