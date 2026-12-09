package com.rag.learning.demorag.controller;

import com.rag.learning.demorag.service.EmbeddingService;
import com.rag.learning.demorag.support.HermeticTestProperties;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * SEC-002 / AC-M1.4-01: in every configuration except an explicit, non-conflicting {@code dev}
 * profile, the debug controller is not registered and every debug route returns 404 without touching
 * embeddings, the vector store or the database. Subclasses select the profile configuration.
 */
@SpringBootTest
@AutoConfigureMockMvc
@HermeticTestProperties
abstract class AbstractDebugEndpointsDisabledTest {

    @Autowired
    protected Environment env;

    @Autowired
    private ApplicationContext context;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private VectorStore vectorStore;

    @Autowired
    private EmbeddingModel embeddingModel;

    @Autowired
    private EmbeddingService embeddingService;

    @Autowired
    private ChatModel chatModel;

    @Autowired
    private DataSource dataSource;

    /** Asserts the profile configuration selected by the subclass. */
    abstract void assertActiveProfiles();

    @Test
    void activeProfilesAreTheIntendedOnes() {
        assertActiveProfiles();
    }

    @Test
    void debugControllerIsNotRegistered() {
        assertThat(context.getBeanNamesForType(DebugController.class)).isEmpty();
    }

    @Test
    void everyDebugRouteReturns404WithoutSideEffects() throws Exception {
        mvc.perform(get("/api/debug/search").param("query", "probe")).andExpect(status().isNotFound());
        mvc.perform(get("/api/debug/config")).andExpect(status().isNotFound());
        mvc.perform(post("/api/debug/add-test-document")).andExpect(status().isNotFound());
        // Same paths with the other HTTP method, and the bare prefix
        mvc.perform(post("/api/debug/search").param("query", "probe")).andExpect(status().isNotFound());
        mvc.perform(post("/api/debug/config")).andExpect(status().isNotFound());
        mvc.perform(get("/api/debug/add-test-document")).andExpect(status().isNotFound());
        mvc.perform(get("/api/debug")).andExpect(status().isNotFound());

        verifyNoInteractions(vectorStore, embeddingModel, embeddingService, chatModel);
        assertThat(((HikariDataSource) dataSource).getHikariPoolMXBean()).isNull();
    }

    @Test
    void existingRagApiRoutesRemainMapped() {
        RequestMappingHandlerMapping mapping = context.getBean("requestMappingHandlerMapping",
                RequestMappingHandlerMapping.class);
        assertThat(mapping.getHandlerMethods().keySet())
                .flatExtracting(info -> info.getPatternValues())
                .contains("/api/rag/v1/ask")
                .noneMatch(pattern -> pattern.startsWith("/api/debug"));
    }
}
