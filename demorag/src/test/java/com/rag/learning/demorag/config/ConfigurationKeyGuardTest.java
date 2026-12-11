package com.rag.learning.demorag.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.ResourcePropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Unknown rag.* / chunking.* keys fail startup (Batch 2B, DEF-021). */
class ConfigurationKeyGuardTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withBean(ConfigurationKeyGuard.class);

    @Test
    void knownKeysStartAndUnknownOrRetiredKeysFailStartup() {
        runner.withPropertyValues("rag.retrieval.top-k=3", "rag.prompt.max-context-tokens=500", "rag.provider.generation-timeout=5s")
                .run(context -> assertThat(context).hasNotFailed());
        for (String retired : new String[] {"rag.retrieval.enable-reranking=false", "rag.retrieval.max-context-length=8000",
                "chunking.chunk-size=1000", "rag.retrieval.topk-typo=1"}) {
            runner.withPropertyValues(retired).run(context -> assertThat(context).hasFailed().getFailure()
                    .rootCause().hasMessageContaining("Unknown configuration key").hasMessageContaining(retired.split("=")[0]));
        }
    }

    @Test
    void relaxedSpellingsOfKnownKeysAreAccepted() {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource("test", Map.of("rag.retrieval.topK", "3",
                "rag.retrieval.similarity_threshold", "0.2")));
        assertThat(ConfigurationKeyGuard.unknownKeys(env, ConfigurationKeyGuard.KNOWN_KEYS)).isEmpty();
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
    void environmentVariablesAndSystemPropertiesAreNotChecked() {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().addFirst(new MapPropertySource(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME,
                Map.of("rag.it.report.dir", "/tmp/x")));
        assertThat(ConfigurationKeyGuard.unknownKeys(env, ConfigurationKeyGuard.KNOWN_KEYS)).isEmpty();
    }
}
