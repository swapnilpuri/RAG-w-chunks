package com.rag.learning.demorag.strategy;

import com.rag.learning.core.registry.ContentAddressedId;
import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.registry.ConfigurationRegistrar;
import com.rag.learning.demorag.config.EmbeddingConfig;
import com.rag.learning.demorag.service.EmbeddingService;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Resolves a strategy name, or a full version id, to a {@link RetrievalStrategy} and its version (ADR-0005 §5).
 * Every {@link RetrievalStrategy} bean is registered at startup; names and v1 ids must be unique, so a
 * configuration mistake fails the start instead of a request. Each version body is
 * {@code {type, parameters, embeddingProfile}}: the effective parameters plus the id of the embedding profile
 * the query vectors are generated with, so a change to either gives a new version (FR-RET-020).
 */
@Component
public class StrategyRegistry {

    /** One registered strategy and its version. */
    public record Entry(RetrievalStrategy strategy, ContentAddressedId version, String embeddingProfileId) {
        public String name() {
            return strategy.name();
        }

        public String configId() {
            return version.id();
        }
    }

    private final Map<String, Entry> byName;
    private final Map<String, Entry> byId;

    public StrategyRegistry(List<RetrievalStrategy> strategies, EmbeddingConfig embedding,
                            ConfigurationRegistrar registrar) {
        ContentAddressedId profile = EmbeddingService.profileOf(embedding);
        registrar.declare(profile);
        Map<String, Entry> names = new LinkedHashMap<>();
        Map<String, Entry> ids = new HashMap<>();
        Map<String, String> legacyIds = new HashMap<>();
        for (RetrievalStrategy s : strategies) {
            ContentAddressedId version = version(s, profile.id());
            Entry entry = new Entry(s, version, profile.id());
            if (names.putIfAbsent(s.name(), entry) != null) {
                throw new IllegalStateException("two retrieval strategies are named " + s.name());
            }
            String other = legacyIds.putIfAbsent(s.legacyId(), s.name());
            if (other != null) {
                throw new IllegalStateException("retrieval strategies " + other + " and " + s.name()
                        + " share the v1 strategyId " + s.legacyId());
            }
            ids.put(version.id(), entry);
            registrar.declare(version);
        }
        this.byName = Collections.unmodifiableMap(names);
        this.byId = Map.copyOf(ids);
    }

    /** The version of a strategy: kind STRATEGY, its name, and the canonical body. */
    public static ContentAddressedId version(RetrievalStrategy s, String embeddingProfileId) {
        if (s.name() == null || !ContentAddressedId.NAME.matcher(s.name()).matches()) {
            throw new IllegalStateException("invalid retrieval strategy name: " + s.name());
        }
        if (s.legacyId() == null || s.legacyId().isBlank() || s.type() == null || s.type().isBlank()
                || s.service() == null || s.service().isBlank()) {
            throw new IllegalStateException("retrieval strategy " + s.name() + " needs a v1 id, a service and a type");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", s.type());
        body.put("parameters", s.parameters() == null ? Map.of() : s.parameters());
        body.put("embeddingProfile", embeddingProfileId);
        try {
            return ContentAddressedId.of(ContentAddressedId.Kind.STRATEGY, s.name(), body);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("retrieval strategy " + s.name() + " has unsupported parameters", e);
        }
    }

    /** The strategy with this name or full id; an unknown one is a 400 INVALID_REQUEST. */
    public Entry resolve(String nameOrId) {
        Entry entry = nameOrId == null ? null
                : ContentAddressedId.isValid(nameOrId) ? byId.get(nameOrId) : byName.get(nameOrId);
        if (entry == null) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST,
                    "Unknown strategy; the available strategies are " + String.join(", ", byName.keySet()) + ".");
        }
        return entry;
    }

    /** The registered strategies, in registration order. */
    public List<Entry> entries() {
        return List.copyOf(byName.values());
    }
}
