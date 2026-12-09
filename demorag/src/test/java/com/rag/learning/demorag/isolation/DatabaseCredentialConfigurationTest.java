package com.rag.learning.demorag.isolation;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * SEC-006a: the packaged application configuration has no usable default database password, and a
 * missing {@code DB_PASSWORD} is a clear configuration failure. The test uses an environment without
 * OS or JVM property sources, so a developer's real variables cannot influence it.
 */
class DatabaseCredentialConfigurationTest {

    private static final String FORMER_DEFAULT = "rag_" + "password";

    @Test
    void datasourcePasswordIsRequiredWithoutDefault() throws Exception {
        Properties main = mainApplicationProperties();
        assertThat(main.getProperty("spring.datasource.password")).isEqualTo("${DB_PASSWORD}");
        assertThat(main.stringPropertyNames())
                .allSatisfy(key -> assertThat(main.getProperty(key)).doesNotContain(FORMER_DEFAULT));
    }

    @Test
    void missingPasswordFailsWithAClearMessage() throws Exception {
        StandardEnvironment env = isolatedEnvironment(mainApplicationProperties());
        assertThatThrownBy(() -> env.getProperty("spring.datasource.password"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("DB_PASSWORD");
    }

    @Test
    void suppliedPasswordIsUsed() throws Exception {
        Properties main = mainApplicationProperties();
        main.setProperty("DB_PASSWORD", "supplied-by-environment");
        assertThat(isolatedEnvironment(main).getProperty("spring.datasource.password"))
                .isEqualTo("supplied-by-environment");
    }

    private static Properties mainApplicationProperties() throws Exception {
        ClassPathResource resource = new ClassPathResource("application.properties");
        assertThat(resource.getURL().toString()).doesNotContain("test-classes");
        return PropertiesLoaderUtils.loadProperties(resource);
    }

    private static StandardEnvironment isolatedEnvironment(Properties properties) {
        StandardEnvironment env = new StandardEnvironment();
        MutablePropertySources sources = env.getPropertySources();
        sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        sources.addFirst(new PropertiesPropertySource("application", properties));
        return env;
    }
}
