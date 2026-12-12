package com.learning.rag.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Unknown configuration keys fail startup (Batch 2B, DEF-021; all sources since REV-B2B-06). A misspelt or
 * retired key (for example {@code chunking.chunk-sise}) is reported instead of being silently ignored.
 *
 * <p><b>Sources checked.</b> Every enumerable property source of the environment:
 * <ul>
 *   <li>application property files (any profile, {@code config/} directories, imported files);</li>
 *   <li>command-line arguments ({@code --chunking.chunk-size=900});</li>
 *   <li>JVM system properties ({@code -Dchunking.chunk-size=900});</li>
 *   <li>{@code SPRING_APPLICATION_JSON}, test property sources and any other enumerable source;</li>
 *   <li>environment variables (the OS environment and the {@code .env} source): only names that are
 *       <em>recognizably owned by this service</em>, that is that map, under Spring Boot's relaxed binding,
 *       into one of its own namespaces ({@link #ownedEnvironmentPrefixes}). For the ingestion service these
 *       are {@code RAG_DATABASE_*}, {@code RAG_INGESTION_*} and {@code CHUNKING_*}. Every other variable
 *       ({@code PATH}, {@code RAG_DB_URL}, {@code RAG_IT_*}, role passwords, another service's namespace) is
 *       not this service's configuration and is ignored.</li>
 * </ul>
 *
 * <p><b>Guarded keys.</b> Dotted keys starting with {@code rag.} or {@code chunking.}, except the reserved
 * {@code rag.it.*} namespace of the database integration-test harness (it is read by test tooling, never by
 * the application).
 *
 * <p><b>Relaxed binding (documented behaviour).</b> A dotted key matches a known key when they are equal
 * ignoring case, dashes and underscores ({@code chunking.chunkSize}, {@code chunking.chunk_size} and
 * {@code chunking.chunk-size} are the same key). An environment variable matches when its name equals the
 * known key upper-cased with dots and dashes removed, ignoring underscores: {@code CHUNKING_CHUNKSIZE} and
 * the legacy {@code CHUNKING_CHUNK_SIZE} both bind {@code chunking.chunk-size}, exactly as Spring Boot binds
 * them.
 */
@Component
public class ConfigurationKeyGuard implements InitializingBean {

    /** Every rag.* / chunking.* key the ingestion service reads. */
    static final Set<String> KNOWN_KEYS = Set.of(
            "rag.database.schema-validation.enabled",
            "rag.ingestion.recover-on-startup",
            // rag.ingestion.instance-lock.enabled is retired (REV-B2B-03-R1): ownership cannot be disabled, and
            // the key now fails startup like any unknown key.
            "rag.ingestion.instance-lock.heartbeat-interval", "rag.ingestion.instance-lock.transaction-timeout",
            // M1.4 (SEC-005): ingestion safety limits (IngestionSafetyProperties).
            "rag.ingestion.safety.max-file-size", "rag.ingestion.safety.max-expanded-size",
            "rag.ingestion.safety.max-compression-ratio", "rag.ingestion.safety.max-archive-entries",
            "rag.ingestion.safety.max-pdf-pages",
            // M1.4 (FR-MDL-013): explicit cloud-usage authorization of the embedding client.
            "rag.ingestion.provider.cloud-enabled",
            "chunking.chunk-size", "chunking.chunk-overlap", "chunking.buffer-size", "chunking.boundary-lookback");

    static final Set<String> GUARDED_PREFIXES = Set.of("rag.", "chunking.");

    /** Reserved for the integration-test harness (system properties such as {@code rag.it.report.dir}). */
    static final String RESERVED_TEST_HARNESS_PREFIX = "rag.it.";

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
        Set<String> environmentKnown = new TreeSet<>();
        known.forEach(k -> {
            normalizedKnown.add(normalize(k));
            environmentKnown.add(environmentForm(k));
        });
        Set<String> ownedEnvironmentPrefixes = ownedEnvironmentPrefixes(known);
        Set<String> unknown = new TreeSet<>();
        for (PropertySource<?> source : environment.getPropertySources()) {
            if (!(source instanceof EnumerablePropertySource<?> enumerable)) {
                continue;
            }
            boolean environmentVariables = isEnvironmentVariables(source);
            for (String name : enumerable.getPropertyNames()) {
                if (environmentVariables && name.indexOf('.') < 0) {
                    String upper = name.toUpperCase(Locale.ROOT);
                    if (ownedEnvironmentPrefixes.stream().anyMatch(upper::startsWith)
                            && !environmentKnown.contains(upper.replace("_", ""))) {
                        unknown.add(name + " (environment variable)");
                    }
                    continue;
                }
                String lower = name.toLowerCase(Locale.ROOT);
                if (GUARDED_PREFIXES.stream().anyMatch(lower::startsWith) && !lower.startsWith(RESERVED_TEST_HARNESS_PREFIX)
                        && !normalizedKnown.contains(normalize(name))) {
                    unknown.add(name);
                }
            }
        }
        return unknown;
    }

    /** The OS environment and sources derived from it (for example the {@code .env} source). */
    private static boolean isEnvironmentVariables(PropertySource<?> source) {
        return source instanceof SystemEnvironmentPropertySource
                || StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME.equals(source.getName())
                || source.getName().endsWith("-" + StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
    }

    /**
     * Environment-variable prefixes of this service's own namespaces: {@code RAG_<SECOND>_} for every
     * {@code rag.<second>.*} key and {@code CHUNKING_} for {@code chunking.*}.
     */
    static Set<String> ownedEnvironmentPrefixes(Set<String> known) {
        Set<String> prefixes = new TreeSet<>();
        for (String key : known) {
            String[] parts = key.split("\\.");
            String namespace = "rag".equals(parts[0]) ? parts[0] + "_" + parts[1] : parts[0];
            prefixes.add(namespace.toUpperCase(Locale.ROOT).replace("-", "") + "_");
        }
        return prefixes;
    }

    private static String normalize(String key) {
        return key.toLowerCase(Locale.ROOT).replace("-", "").replace("_", "");
    }

    /** {@code chunking.chunk-size} to {@code CHUNKINGCHUNKSIZE} (compared with underscores removed). */
    private static String environmentForm(String key) {
        return key.toUpperCase(Locale.ROOT).replace(".", "").replace("-", "").replace("_", "");
    }
}
