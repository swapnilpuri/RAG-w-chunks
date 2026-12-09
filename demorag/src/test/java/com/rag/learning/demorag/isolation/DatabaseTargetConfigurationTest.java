package com.rag.learning.demorag.isolation;

import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * M1.1-B (ARCH-001, HD-04): the packaged configuration targets the root development database with the
 * least-privilege runtime role, never the retired legacy database, and leaves all schema management to
 * the explicit migration step.
 */
class DatabaseTargetConfigurationTest {

    private static Properties mainApplicationProperties() throws Exception {
        ClassPathResource resource = new ClassPathResource("application.properties");
        assertThat(resource.getURL().toString()).doesNotContain("test-classes");
        return PropertiesLoaderUtils.loadProperties(resource);
    }

    @Test
    void defaultsToTheRootDatabaseAndNeverToTheLegacyOne() throws Exception {
        Properties main = mainApplicationProperties();
        assertThat(main.getProperty("spring.datasource.url"))
                .isEqualTo("${RAG_DB_URL:jdbc:postgresql://127.0.0.1:55432/rag_studio}")
                .doesNotContain("rag_db").doesNotContain(":5432/");
        assertThat(main.getProperty("spring.datasource.username")).isEqualTo("${DB_USERNAME:rag_reader}");
        assertThat(main.stringPropertyNames()).allSatisfy(key ->
                assertThat(main.getProperty(key)).doesNotContain("rag_user").doesNotContain("/rag_db"));
    }

    @Test
    void theServiceNeverManagesTheSchema() throws Exception {
        Properties main = mainApplicationProperties();
        assertThat(main.getProperty("rag.database.schema-validation.enabled")).isEqualTo("true");
        assertThat(main.getProperty("spring.flyway.enabled")).isEqualTo("false");
        assertThat(main.getProperty("spring.sql.init.mode")).isEqualTo("never");
        assertThat(main.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("none");
        assertThat(main.getProperty("spring.jpa.generate-ddl")).isEqualTo("false");
        assertThat(main.getProperty("spring.ai.vectorstore.pgvector.initialize-schema")).isEqualTo("false");
    }
}
