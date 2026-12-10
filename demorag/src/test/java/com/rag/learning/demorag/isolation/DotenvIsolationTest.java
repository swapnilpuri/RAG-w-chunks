package com.rag.learning.demorag.isolation;

import io.github.cdimascio.dotenv.Dotenv;
import me.paulschwarz.springdotenv.DotenvPropertySource;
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
 * the Spring environment. springboot4-dotenv registers an EnvironmentPostProcessor that runs for every
 * SpringApplication, so this test starts a real (empty) SpringApplication rather than inspecting
 * configuration only.
 *
 * <p>SEC-004a: spring-dotenv 4 (Boot 3 run listener, classpath {@code .env.properties}) was replaced by
 * its Boot 4 integration, configured through {@code springdotenv.*}. The positive control proves that
 * the library is active under Spring Boot 4 and still loads a {@code .env} file when pointed at one, so
 * the isolation comes from the test configuration and the developer behaviour is preserved.
 */
class DotenvIsolationTest {

    private static final String SENTINEL_KEY = "HERMETIC_DOTENV_SENTINEL";
    private static final String SENTINEL_VALUE = "sentinel-value-must-never-be-loaded";
    private static final String HERMETIC_GOOGLE_API_KEY = "hermetic-test-dummy-not-a-key";

    /** Deliberately not a @Configuration class, so component scanning never picks it up. */
    static class EmptyApplication {
    }

    @Test
    void testClasspathRedirectsSpringDotenvToANonExistentFile() throws Exception {
        ClassPathResource resource = new ClassPathResource("config/application.properties");
        assertThat(resource.exists()).isTrue();
        assertThat(resource.getURL().toString())
                .as("the test-only config/application.properties must come from the test classpath")
                .contains("test-classes");
        Properties config = PropertiesLoaderUtils.loadProperties(resource);
        assertThat(config.getProperty("springdotenv.filename")).isEqualTo(".env.hermetic-disabled-must-not-exist");
        assertThat(config.getProperty("springdotenv.directory")).isEqualTo("./.hermetic-dotenv-disabled");
        assertThat(config.getProperty("springdotenv.export-to-system-properties")).isEqualTo("false");
        assertThat(Path.of(config.getProperty("springdotenv.directory"))).doesNotExist();
        assertThat(new ClassPathResource(".env.properties").exists())
                .as("the spring-dotenv 4 configuration file is retired and must not linger on the classpath")
                .isFalse();
    }

    @Test
    void sentinelDotenvInTheWorkingDirectoryIsNotLoaded() throws Exception {
        Path cwd = hermeticWorkingDirectory();
        Path sentinel = writeSentinelDotenv(cwd);
        try {
            // Control: with default settings dotenv-java would load this file from the working directory.
            assertThat(Dotenv.configure().directory(cwd.toString()).load().get(SENTINEL_KEY))
                    .isEqualTo(SENTINEL_VALUE);

            try (ConfigurableApplicationContext context = emptyApplication().run()) {
                ConfigurableEnvironment env = context.getEnvironment();
                // Under Spring Boot 4 the library registers its source as a system-environment property source
                // (relaxed binding), placed after the real system environment.
                assertThat(env.getPropertySources()
                        .contains(DotenvPropertySource.DOTENV_SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME))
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

    @Test
    void positiveControlSpringBoot4IntegrationLoadsADotenvButRealEnvironmentWins() throws Exception {
        Path cwd = hermeticWorkingDirectory();
        assumeTrue(HERMETIC_GOOGLE_API_KEY.equals(System.getenv("GOOGLE_API_KEY")),
                "requires the Surefire hermetic environment variables (always set in Maven and CI runs)");
        Path sentinel = writeSentinelDotenv(cwd);
        try (ConfigurableApplicationContext context = emptyApplication()
                .run("--springdotenv.directory=" + cwd, "--springdotenv.filename=.env")) {
            ConfigurableEnvironment env = context.getEnvironment();
            assertThat(env.getProperty(SENTINEL_KEY))
                    .as("springboot4-dotenv loads .env entries under Spring Boot 4 when pointed at the file")
                    .isEqualTo(SENTINEL_VALUE);
            assertThat(env.getProperty("GOOGLE_API_KEY"))
                    .as("a real environment variable always wins over a .env entry")
                    .isEqualTo(HERMETIC_GOOGLE_API_KEY);
            assertThat(System.getProperty(SENTINEL_KEY))
                    .as(".env entries are not exported to JVM system properties")
                    .isNull();
        } finally {
            Files.deleteIfExists(sentinel);
        }
    }

    private static SpringApplicationBuilder emptyApplication() {
        return new SpringApplicationBuilder(EmptyApplication.class)
                .web(WebApplicationType.NONE)
                .bannerMode(Banner.Mode.OFF)
                .logStartupInfo(false);
    }

    private static Path hermeticWorkingDirectory() {
        String workDir = System.getProperty("hermetic.test.workdir");
        assumeTrue(workDir != null,
                "requires the Maven Surefire hermetic working directory (always set in Maven and CI runs)");
        Path cwd = Path.of("").toAbsolutePath().normalize();
        assertThat(cwd).as("surefire runs tests in the build-owned working directory")
                .isEqualTo(Path.of(workDir).toAbsolutePath().normalize());
        return cwd;
    }

    private static Path writeSentinelDotenv(Path cwd) throws Exception {
        Path sentinel = cwd.resolve(".env");
        assertThat(sentinel).as("the build-owned working directory never holds a real .env").doesNotExist();
        Files.writeString(sentinel,
                SENTINEL_KEY + "=" + SENTINEL_VALUE + "\n"
                        + "GOOGLE_API_KEY=" + SENTINEL_VALUE + "\n"
                        + "DB_PASSWORD=" + SENTINEL_VALUE + "\n",
                StandardCharsets.UTF_8);
        return sentinel;
    }
}
