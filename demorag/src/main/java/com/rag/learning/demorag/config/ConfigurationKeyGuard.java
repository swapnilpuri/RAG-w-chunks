package com.rag.learning.demorag.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Unknown configuration keys fail startup (Batch 2B, DEF-021). Every {@code rag.*} and {@code chunking.*}
 * key in the configuration files, command-line arguments and test property sources must be one this
 * service reads; a misspelt or retired key (for example the former {@code rag.retrieval.enable-reranking})
 * is reported instead of being silently ignored. Operating-system environment variables and JVM system
 * properties are not checked (they are shared with other tools); relaxed names are compared without
 * dashes, underscores and case.
 */
@Component
public class ConfigurationKeyGuard implements InitializingBean {

    /** Every rag.* / chunking.* key demorag reads. chunking.* belongs to the ingestion service only. */
    static final Set<String> KNOWN_KEYS = Set.of(
            "rag.database.schema-validation.enabled",
            "rag.retrieval.top-k", "rag.retrieval.candidates", "rag.retrieval.ef-search",
            "rag.retrieval.similarity-threshold", "rag.retrieval.mode", "rag.retrieval.fallback-to-exact",
            "rag.retrieval.fetch-adjacent-chunks", "rag.retrieval.adjacent-chunk-count",
            "rag.prompt.max-context-tokens",
            "rag.provider.generation-timeout", "rag.provider.query-embedding-timeout",
            "rag.provider.failure-threshold", "rag.provider.open-duration");

    static final Set<String> GUARDED_PREFIXES = Set.of("rag.", "chunking.");

    private final ConfigurableEnvironment environment;

    public ConfigurationKeyGuard(ConfigurableEnvironment environment) {
        this.environment = environment;
    }

    @Override
    public void afterPropertiesSet() {
        Set<String> unknown = unknownKeys(environment, KNOWN_KEYS);
        if (!unknown.isEmpty()) {
            throw new IllegalStateException("Unknown configuration key(s) " + unknown + "; known rag.*/chunking.* keys: "
                    + new TreeSet<>(KNOWN_KEYS));
        }
    }

    static Set<String> unknownKeys(ConfigurableEnvironment environment, Set<String> known) {
        Set<String> normalizedKnown = new TreeSet<>();
        known.forEach(k -> normalizedKnown.add(normalize(k)));
        Set<String> unknown = new TreeSet<>();
        for (PropertySource<?> source : environment.getPropertySources()) {
            if (StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME.equals(source.getName())
                    || StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME.equals(source.getName())
                    || !(source instanceof EnumerablePropertySource<?> enumerable)) {
                continue;
            }
            for (String name : enumerable.getPropertyNames()) {
                String lower = name.toLowerCase(Locale.ROOT);
                if (GUARDED_PREFIXES.stream().anyMatch(lower::startsWith) && !normalizedKnown.contains(normalize(name))) {
                    unknown.add(name);
                }
            }
        }
        return unknown;
    }

    private static String normalize(String key) {
        return key.toLowerCase(Locale.ROOT).replace("-", "").replace("_", "");
    }
}
