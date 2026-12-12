package com.rag.learning.demorag.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.SimpleCommandLinePropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.ResourcePropertySource;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unknown rag.* / chunking.* keys fail startup (Batch 2B, DEF-021), in every supported configuration source
 * (REV-B2B-06): property files, command-line arguments, JVM system properties and the environment variables
 * of demorag's own namespaces. Unrelated environment variables are never rejected.
 */
class ConfigurationKeyGuardTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withBean(ConfigurationKeyGuard.class);

    private static Set<String> unknown(org.springframework.core.env.PropertySource<?> source) {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(source);
        return ConfigurationKeyGuard.unknownKeys(env, ConfigurationKeyGuard.KNOWN_KEYS);
    }

    @Test
    void knownKeysStartAndUnknownOrRetiredKeysFailStartup() {
        runner.withPropertyValues("rag.retrieval.top-k=3", "rag.prompt.max-context-tokens=500", "rag.provider.generation-timeout=5s",
                        "rag.prompt.max-prompt-tokens=4096", "rag.prompt.answer-tokens=512", "rag.provider.max-concurrent-calls=4")
                .run(context -> assertThat(context).hasNotFailed());
        for (String retired : new String[] {"rag.retrieval.enable-reranking=false", "rag.retrieval.max-context-length=8000",
                "chunking.chunk-size=1000", "rag.retrieval.topk-typo=1"}) {
            runner.withPropertyValues(retired).run(context -> assertThat(context).hasFailed().getFailure()
                    .rootCause().hasMessageContaining("Unknown configuration key").hasMessageContaining(retired.split("=")[0]));
        }
    }

    @Test
    void relaxedSpellingsOfKnownKeysAreAccepted() {
        assertThat(unknown(new MapPropertySource("test", Map.of("rag.retrieval.topK", "3",
                "rag.retrieval.similarity_threshold", "0.2", "rag.prompt.maxPromptTokens", "4096")))).isEmpty();
    }

    @Test
    void theShippedConfigurationHasNoUnknownKeys() throws Exception {
        for (String file : new String[] {"application.properties", "application-dev.properties", "application-test.properties"}) {
            StandardEnvironment env = new StandardEnvironment();
            env.getPropertySources().addFirst(new ResourcePropertySource(new ClassPathResource(file)));
            assertThat(ConfigurationKeyGuard.unknownKeys(env, ConfigurationKeyGuard.KNOWN_KEYS)).as(file).isEmpty();
        }
    }

    @Test
    void commandLineArgumentsAreChecked() {
        assertThat(unknown(new SimpleCommandLinePropertySource("--rag.retrieval.top-k=3", "--server.port=1"))).isEmpty();
        assertThat(unknown(new SimpleCommandLinePropertySource("--rag.retrieval.enable-reranking=true")))
                .containsExactly("rag.retrieval.enable-reranking");
        assertThat(unknown(new SimpleCommandLinePropertySource("--rag.prompt.max-prompt-token=10")))
                .containsExactly("rag.prompt.max-prompt-token");
    }

    @Test
    void jvmSystemPropertiesAreChecked() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("rag.retrieval.top-k", "3");
        props.put("java.io.tmpdir", "/tmp");
        props.put("rag.it.report.dir", "/tmp/x"); // reserved for the integration-test harness
        assertThat(unknown(new MapPropertySource(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME, props))).isEmpty();
        assertThat(unknown(new MapPropertySource(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME,
                Map.of("rag.retrieval.max-context-length", "8000"))))
                .containsExactly("rag.retrieval.max-context-length");
    }

    @Test
    void aRetiredJvmSystemPropertyFailsStartup() {
        runner.withSystemProperties("rag.retrieval.enable-reranking=true").run(context -> assertThat(context).hasFailed()
                .getFailure().rootCause().hasMessageContaining("rag.retrieval.enable-reranking"));
    }

    @Test
    void ownedEnvironmentVariablesAreCheckedWithRelaxedBinding() {
        Map<String, Object> ok = new LinkedHashMap<>();
        ok.put("RAG_RETRIEVAL_TOPK", "3");
        ok.put("RAG_RETRIEVAL_TOP_K", "3");
        ok.put("RAG_PROMPT_MAX_PROMPT_TOKENS", "4096");
        ok.put("RAG_PROVIDER_OPENDURATION", "30s");
        ok.put("RAG_DATABASE_SCHEMA_VALIDATION_ENABLED", "true");
        assertThat(unknown(new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, ok)))
                .isEmpty();

        Map<String, Object> bad = new LinkedHashMap<>();
        bad.put("RAG_RETRIEVAL_TOPKK", "3");                    // misspelt
        bad.put("RAG_RETRIEVAL_ENABLE_RERANKING", "false");     // retired
        bad.put("RAG_PROMPT_MAX_CONTEXT_LENGTH", "8000");       // retired spelling of the old budget
        assertThat(unknown(new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, bad)))
                .containsExactlyInAnyOrder("RAG_RETRIEVAL_TOPKK (environment variable)",
                        "RAG_RETRIEVAL_ENABLE_RERANKING (environment variable)",
                        "RAG_PROMPT_MAX_CONTEXT_LENGTH (environment variable)");
    }

    @Test
    void unrelatedEnvironmentVariablesAreNeverRejected() {
        Map<String, Object> env = new LinkedHashMap<>();
        for (String name : new String[] {"PATH", "HOME", "GOOGLE_API_KEY", "DB_PASSWORD", "RAG_DB_URL", "RAG_DB_PASSWORD",
                "RAG_READER_PASSWORD", "RAG_IT_ADMIN_PASSWORD", "RAG_IT_LOG", "RAG_INGESTION_RECOVER_ON_STARTUP",
                "CHUNKING_CHUNK_SIZE", "RAGTIME"}) {
            env.put(name, "x");
        }
        assertThat(unknown(new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, env)))
                .isEmpty();
    }

    @Test
    void theOwnedEnvironmentNamespacesAreThoseOfTheKnownKeys() {
        assertThat(ConfigurationKeyGuard.ownedEnvironmentPrefixes(ConfigurationKeyGuard.KNOWN_KEYS))
                // M1.4 (SEC-001, SEC-010) adds the rag.security.* and rag.cors.* namespaces (superseded assertion
                // SA-M1.4-01, docs/milestones/M1.4/SUPERSEDED_TEST_ASSERTIONS.md).
                .containsExactlyInAnyOrder("RAG_DATABASE_", "RAG_RETRIEVAL_", "RAG_PROMPT_", "RAG_PROVIDER_",
                        "RAG_SECURITY_", "RAG_CORS_", "RAG_ACCESS_", "RAG_TRACE_", "RAG_BUDGET_",
                        "RAG_PRICING_");
        // M3.2 (ADR-0007) adds rag.access.* (superseded assertion SA-M3-05, docs/milestones/M3/SUPERSEDED_TEST_ASSERTIONS.md).
    }
}
