package com.rag.learning.demorag.it;

import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * The SQL behind the Studio catalogue (ADR-0010), against a disposable, migrated PostgreSQL 17 database read by
 * rag_reader: the knowledge-base list is the caller's readable set (an anonymous caller sees the OPEN
 * {@code kb-default} and never a RESTRICTED one), and the registry list reads {@code rag_config_version} with its
 * kind filter and limit. No model is called.
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
class StudioCatalogIT {

    private static String database;

    @Autowired
    private MockMvc mvc;

    private final ObjectMapper json = new ObjectMapper();

    @DynamicPropertySource
    static void disposableDatabase(DynamicPropertyRegistry registry) throws Exception {
        DisposablePostgres.require(Server.PG17);
        database = DisposablePostgres.freshMigratedDatabase("studio");
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement()) {
            s.execute("INSERT INTO knowledge_base (id, name, visibility, created_by) VALUES "
                    + "('kb-sec', 'Security', 'RESTRICTED', 'migration:test')");
        }
        registry.add("spring.datasource.url", () -> DisposablePostgres.url(Server.PG17, database));
        registry.add("spring.datasource.username", () -> SchemaContract.ROLE_READER);
        registry.add("spring.datasource.password", () -> DisposablePostgres.rolePassword(SchemaContract.ROLE_READER));
        registry.add("rag.database.schema-validation.enabled", () -> "true");
    }

    @AfterAll
    static void dropDatabases() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> items(String path) throws Exception {
        String body = mvc.perform(get(path)).andReturn().getResponse().getContentAsString();
        return (List<Map<String, Object>>) json.readValue(body, Map.class).get("items");
    }

    @Test
    void anAnonymousCallerSeesOnlyTheOpenKnowledgeBase() throws Exception {
        assertThat(items("/api/rag/v1/knowledge-bases")).extracting(i -> i.get("id")).containsExactly("kb-default");
    }

    @Test
    @SuppressWarnings("unchecked")
    void theRegistryListReadsTheStoredVersionsWithItsFilterAndLimit() throws Exception {
        List<Map<String, Object>> embedding = items("/api/rag/v1/registry?kind=EMBEDDING");
        assertThat(embedding).allSatisfy(i -> assertThat(i.get("kind")).isEqualTo("EMBEDDING"));
        Map<String, Object> legacy = embedding.stream().filter(i -> "legacy-unversioned".equals(i.get("name")))
                .findFirst().orElseThrow();
        assertThat((String) legacy.get("id")).matches("embedding:legacy-unversioned:[0-9a-f]{16}");
        assertThat(((String) legacy.get("id")).substring(29)).isEqualTo(((String) legacy.get("bodySha256")).substring(0, 16));
        assertThat(legacy.get("body")).isInstanceOf(Map.class);
        assertThat((String) legacy.get("createdAt")).endsWith("Z");
        assertThat(items("/api/rag/v1/registry?kind=PROMPT")).allSatisfy(i -> assertThat(i.get("kind")).isEqualTo("PROMPT"));
        assertThat(items("/api/rag/v1/registry?limit=1")).hasSize(1);
    }
}
