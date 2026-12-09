package com.rag.learning.demorag.isolation;

import io.github.cdimascio.dotenv.Dotenv;
import org.junit.jupiter.api.Test;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * TEST-003 / SEC-006a / AC-M1.4-04: a `.env` file in the test JVM's working directory must not reach
 * the Spring environment. spring-dotenv registers a SpringApplicationRunListener that runs for every
 * SpringApplication, so this test starts a real (empty) SpringApplication rather than inspecting
 * configuration only.
 */
class DotenvIsolationTest {

    private static final String SENTINEL_KEY = "HERMETIC_DOTENV_SENTINEL";
    private static final String SENTINEL_VALUE = "sentinel-value-must-never-be-loaded";

    /** Deliberately not a @Configuration class, so component scanning never picks it up. */
    static class EmptyApplication {
    }

    @Test
    void testClasspathRedirectsSpringDotenvToANonExistentFile() throws Exception {
        ClassPathResource resource = new ClassPathResource(".env.properties");
        assertThat(resource.exists()).isTrue();
        assertThat(resource.getURL().toString())
                .as("the test-only .env.properties must win on the test classpath")
                .contains("test-classes");
        Properties config = PropertiesLoaderUtils.loadProperties(resource);
        assertThat(config.getProperty("filename")).isEqualTo(".env.hermetic-disabled-must-not-exist");
        assertThat(config.getProperty("directory")).isEqualTo("./.hermetic-dotenv-disabled");
        assertThat(Path.of(config.getProperty("directory"))).doesNotExist();
    }

    @Test
    void sentinelDotenvInTheWorkingDirectoryIsNotLoaded() throws Exception {
        String workDir = System.getProperty("hermetic.test.workdir");
        assumeTrue(workDir != null,
                "requires the Maven Surefire hermetic working directory (always set in Maven and CI runs)");
        Path cwd = Path.of("").toAbsolutePath().normalize();
        assertThat(cwd).as("surefire runs tests in the build-owned working directory")
                .isEqualTo(Path.of(workDir).toAbsolutePath().normalize());

        Path sentinel = cwd.resolve(".env");
        assertThat(sentinel).as("the build-owned working directory never holds a real .env").doesNotExist();
        Files.writeString(sentinel,
                SENTINEL_KEY + "=" + SENTINEL_VALUE + "\n"
                        + "GOOGLE_API_KEY=" + SENTINEL_VALUE + "\n"
                        + "DB_PASSWORD=" + SENTINEL_VALUE + "\n",
                StandardCharsets.UTF_8);
        try {
            // Control: with default settings dotenv-java would load this file from the working directory.
            assertThat(Dotenv.configure().directory(cwd.toString()).load().get(SENTINEL_KEY))
                    .isEqualTo(SENTINEL_VALUE);

            try (ConfigurableApplicationContext context = new SpringApplicationBuilder(EmptyApplication.class)
                    .web(WebApplicationType.NONE)
                    .bannerMode(Banner.Mode.OFF)
                    .logStartupInfo(false)
                    .run()) {
                ConfigurableEnvironment env = context.getEnvironment();
                assertThat(env.getPropertySources().contains("env"))
                        .as("spring-dotenv did run (isolation comes from its configuration, not from its absence)")
                        .isTrue();
                assertThat(env.getProperty(SENTINEL_KEY)).isNull();
                assertThat(env.getProperty("GOOGLE_API_KEY")).isNotEqualTo(SENTINEL_VALUE);
                assertThat(env.getProperty("DB_PASSWORD")).isNotEqualTo(SENTINEL_VALUE);
            }
        } finally {
            Files.deleteIfExists(sentinel);
        }
    }
}
