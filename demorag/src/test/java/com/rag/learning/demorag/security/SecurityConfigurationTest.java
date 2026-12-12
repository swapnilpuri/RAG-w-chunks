package com.rag.learning.demorag.security;

import com.rag.learning.demorag.config.ApiSecurityProperties;
import com.rag.learning.demorag.config.SecurityConfigProbe;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Startup refusals of the interim API protection and the production defaults of the packaged configuration
 * (M1.4, SEC-001, SEC-003, SEC-010, HD-11a, FR-MDL-013, ARCH-004a). The hermetic test configuration overrides
 * some of these defaults for its Mockito doubles; this test reads the packaged files themselves.
 */
class SecurityConfigurationTest {

    static Properties packaged(String file) throws Exception {
        return PropertiesLoaderUtils.loadProperties(new ClassPathResource(file));
    }

    static ApiSecurityProperties bind(Properties properties) {
        return new Binder(new MapConfigurationPropertySource(properties))
                .bindOrCreate("rag.security", ApiSecurityProperties.class);
    }

    @Test
    void thePackagedDefaultsAreSecure() throws Exception {
        Properties p = packaged("application.properties");
        assertThat(p.getProperty("rag.security.enabled")).isEqualTo("true");
        assertThat(p.getProperty("rag.provider.cloud-enabled")).isEqualTo("false");
        assertThat(p.getProperty("server.address")).isEqualTo("127.0.0.1");
        assertThat(p.getProperty("rag.cors.allowed-origins")).isEqualTo("http://localhost:4200");
        assertThat(p.getProperty("management.endpoints.web.exposure.include")).isEqualTo("health,prometheus");
        assertThat(p.getProperty("management.endpoint.health.show-details")).isEqualTo("never");
        assertThat(p.getProperty("management.endpoint.health.group.readiness.include")).contains("db");
        assertThat(p).doesNotContainKey("rag.security.api-keys");
        // SEC-003: no DEBUG or TRACE logger in the default profile.
        p.stringPropertyNames().stream().filter(k -> k.startsWith("logging.level."))
                .forEach(k -> assertThat(p.getProperty(k)).as(k).isIn("INFO", "WARN", "ERROR"));
    }

    @Test
    void securityEnabledWithoutAKeyRefusesToStartWithThePackagedConfiguration() throws Exception {
        ApiSecurityProperties properties = bind(packaged("application.properties"));
        assertThat(properties.isEnabled()).isTrue();
        assertThatThrownBy(() -> SecurityConfigProbe.validate(properties))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("RAG_SECURITY_API_KEYS");
    }

    @Test
    void shortKeysAreRefusedAndValidKeysAccepted() {
        ApiSecurityProperties p = new ApiSecurityProperties();
        p.setApiKeys(List.of("short-key"));
        assertThatThrownBy(() -> SecurityConfigProbe.validate(p)).hasMessageContaining("at least 24");
        p.setApiKeys(List.of("a-valid-key-of-24-chars-x", "  "));
        assertThatCode(() -> SecurityConfigProbe.validate(p)).doesNotThrowAnyException();
    }

    @Test
    void theDevProfileDisablesTheKeyCheckOnlyOnALoopbackListener() throws Exception {
        Properties dev = packaged("application.properties");
        dev.putAll(packaged("application-dev.properties"));
        assertThat(bind(dev).isEnabled()).isFalse();
        assertThat(dev.getProperty("server.address")).isEqualTo("127.0.0.1");
        assertThatCode(() -> SecurityConfigProbe.requireLoopback("127.0.0.1")).doesNotThrowAnyException();
        assertThatCode(() -> SecurityConfigProbe.requireLoopback("::1")).doesNotThrowAnyException();
        for (String exposed : new String[] {null, " ", "0.0.0.0", "192.0.2.10"}) {
            assertThatThrownBy(() -> SecurityConfigProbe.requireLoopback(exposed)).as(String.valueOf(exposed))
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    /** REV-G1-01: a separate management server would serve the actuator without the API-key filter. */
    @Test
    void aSeparateManagementServerIsRefused() throws Exception {
        for (String[] allowed : new String[][] {{null, "8081"}, {" ", "8081"}, {"-1", "8081"}, {"8081", "8081"},
                {"8080", null}}) {
            assertThatCode(() -> SecurityConfigProbe.requireSharedManagementServer(allowed[0], allowed[1]))
                    .as(String.join("/", String.valueOf(allowed[0]), String.valueOf(allowed[1])))
                    .doesNotThrowAnyException();
        }
        for (String[] refused : new String[][] {{"9090", "8081"}, {"0", "0"}, {"0", "8081"}, {"8081", null}}) {
            assertThatThrownBy(() -> SecurityConfigProbe.requireSharedManagementServer(refused[0], refused[1]))
                    .as(refused[0] + "/" + refused[1]).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("management.server.port");
        }
        assertThat(packaged("application.properties")).doesNotContainKey("management.server.port");
    }

    /** REV-G1-01: the canonical-form test behind every exemption. */
    @Test
    void canonicalFormIsStrict() {
        for (String canonical : new String[] {"/", "/api/rag/v1/health", "/actuator/health/liveness", "/a/b/"}) {
            assertThat(SecurityConfigProbe.isCanonical(canonical)).as(canonical).isTrue();
        }
        for (String other : new String[] {"", "api", "//api", "/a//b", "/./a", "/a/.", "/a/..", "/a/../b", "/%61pi",
                "/a;b", "/a\\b", "/a b", "/a\tb", "/caf\u00e9", "/a\u007f"}) {
            assertThat(SecurityConfigProbe.isCanonical(other)).as(other).isFalse();
        }
    }

    @Test
    void keysAreReadFromTheEnvironmentAsOneCommaSeparatedValue() {
        Properties env = new Properties();
        env.putAll(Map.of("rag.security.api-keys", "first-key-0123456789-abcd,second-key-0123456789-abc"));
        assertThat(bind(env).getApiKeys()).containsExactly("first-key-0123456789-abcd", "second-key-0123456789-abc");
    }
}
