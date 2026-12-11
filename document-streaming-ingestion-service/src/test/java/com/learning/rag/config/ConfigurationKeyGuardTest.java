package com.learning.rag.config;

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
 * of this service's own namespaces. Unrelated environment variables are never rejected.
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
        runner.withPropertyValues("chunking.chunk-size=900", "rag.ingestion.recover-on-startup=false",
                        "rag.ingestion.instance-lock.heartbeat-interval=2s", "rag.ingestion.instance-lock.transaction-timeout=30s")
                .run(context -> assertThat(context).hasNotFailed());
        // rag.ingestion.instance-lock.enabled is retired (REV-B2B-03-R1): ownership cannot be switched off.
        for (String retired : new String[] {"chunking.chunk-sise=1000", "rag.retrieval.top-k=5", "rag.ingestion.typo=1",
                "rag.ingestion.instance-lock.enabled=false", "rag.ingestion.instance-lock.enabled=true"}) {
            runner.withPropertyValues(retired).run(context -> assertThat(context).hasFailed().getFailure()
                    .rootCause().hasMessageContaining("Unknown configuration key").hasMessageContaining(retired.split("=")[0]));
        }
    }

    @Test
    void relaxedSpellingsOfKnownKeysAreAccepted() {
        assertThat(unknown(new MapPropertySource("test", Map.of("chunking.chunkSize", "900",
                "chunking.boundary_lookback", "50", "RAG.INGESTION.RECOVER-ON-STARTUP", "true")))).isEmpty();
    }

    @Test
    void theShippedConfigurationHasNoUnknownKeys() throws Exception {
        for (String file : new String[] {"application.properties", "application-test.properties"}) {
            StandardEnvironment env = new StandardEnvironment();
            env.getPropertySources().addFirst(new ResourcePropertySource(new ClassPathResource(file)));
            assertThat(ConfigurationKeyGuard.unknownKeys(env, ConfigurationKeyGuard.KNOWN_KEYS)).as(file).isEmpty();
        }
    }

    @Test
    void commandLineArgumentsAreChecked() {
        assertThat(unknown(new SimpleCommandLinePropertySource("--chunking.chunk-size=900", "--server.port=1"))).isEmpty();
        assertThat(unknown(new SimpleCommandLinePropertySource("--chunking.chunk-sise=900")))
                .containsExactly("chunking.chunk-sise");
        assertThat(unknown(new SimpleCommandLinePropertySource("--rag.ingestion.recover-on-start=true")))
                .containsExactly("rag.ingestion.recover-on-start");
    }

    @Test
    void jvmSystemPropertiesAreChecked() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("chunking.chunk-size", "900");
        props.put("java.io.tmpdir", "/tmp");
        props.put("rag.it.report.dir", "/tmp/x"); // reserved for the integration-test harness
        props.put("rag.it.skip-unit-tests", "true");
        assertThat(unknown(new MapPropertySource(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME, props))).isEmpty();

        assertThat(unknown(new MapPropertySource(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME,
                Map.of("chunking.chunk-sise", "900", "rag.ingestion.recover-on-startupp", "true"))))
                .containsExactlyInAnyOrder("chunking.chunk-sise", "rag.ingestion.recover-on-startupp");
    }

    @Test
    void aMisspeltJvmSystemPropertyFailsStartup() {
        runner.withSystemProperties("chunking.chunk-sise=900").run(context -> assertThat(context).hasFailed()
                .getFailure().rootCause().hasMessageContaining("chunking.chunk-sise"));
        runner.withSystemProperties("chunking.chunk-size=900").run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void ownedEnvironmentVariablesAreCheckedWithRelaxedBinding() {
        Map<String, Object> ok = new LinkedHashMap<>();
        ok.put("CHUNKING_CHUNKSIZE", "900");          // canonical form
        ok.put("CHUNKING_CHUNK_SIZE", "900");         // legacy form (dashes as underscores)
        ok.put("RAG_INGESTION_RECOVERONSTARTUP", "true");
        ok.put("RAG_INGESTION_INSTANCE_LOCK_HEARTBEAT_INTERVAL", "5s");
        ok.put("RAG_DATABASE_SCHEMAVALIDATION_ENABLED", "true");
        assertThat(unknown(new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, ok)))
                .isEmpty();

        Map<String, Object> bad = new LinkedHashMap<>();
        bad.put("CHUNKING_CHUNK_SISE", "900");                  // misspelt
        bad.put("RAG_INGESTION_RECOVER_ON_START", "true");      // misspelt
        bad.put("RAG_DATABASE_SCHEMA_CHECK", "true");           // unknown key in an owned namespace
        bad.put("RAG_INGESTION_INSTANCE_LOCK_ENABLED", "false"); // retired: ownership cannot be disabled (REV-B2B-03-R1)
        assertThat(unknown(new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, bad)))
                .containsExactlyInAnyOrder("CHUNKING_CHUNK_SISE (environment variable)",
                        "RAG_INGESTION_RECOVER_ON_START (environment variable)",
                        "RAG_DATABASE_SCHEMA_CHECK (environment variable)",
                        "RAG_INGESTION_INSTANCE_LOCK_ENABLED (environment variable)");
    }

    @Test
    void unrelatedEnvironmentVariablesAreNeverRejected() {
        Map<String, Object> env = new LinkedHashMap<>();
        for (String name : new String[] {"PATH", "HOME", "JAVA_HOME", "GOOGLE_API_KEY", "DB_PASSWORD", "RAG_DB_URL",
                "RAG_DB_PASSWORD", "RAG_DB_PORT", "RAG_INGEST_PASSWORD", "RAG_READER_PASSWORD", "RAG_MIGRATOR_PASSWORD",
                "RAG_IT_ADMIN_PASSWORD", "RAG_IT_M2", "RAG_HOSTS_GLIBC_SELFTEST", "RAG_RESTORED_DB_PASSWORD",
                "RAG_RETRIEVAL_TOP_K", "RAG_PROVIDER_OPEN_DURATION", "RAGTIME", "CHUNKINGTOOL"}) {
            env.put(name, "x");
        }
        assertThat(unknown(new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, env)))
                .isEmpty();
    }

    @Test
    void theDotenvSourceIsCheckedLikeTheEnvironment() {
        assertThat(unknown(new MapPropertySource("dotenvPropertySource-systemEnvironment",
                Map.of("CHUNKING_CHUNK_SISE", "1", "RAG_DB_URL", "x", "GOOGLE_API_KEY", "y"))))
                .containsExactly("CHUNKING_CHUNK_SISE (environment variable)");
    }

    @Test
    void theOwnedEnvironmentNamespacesAreThoseOfTheKnownKeys() {
        assertThat(ConfigurationKeyGuard.ownedEnvironmentPrefixes(ConfigurationKeyGuard.KNOWN_KEYS))
                .containsExactlyInAnyOrder("RAG_DATABASE_", "RAG_INGESTION_", "CHUNKING_");
    }
}
