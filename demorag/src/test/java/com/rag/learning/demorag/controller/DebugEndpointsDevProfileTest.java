package com.rag.learning.demorag.controller;

import com.rag.learning.demorag.service.EmbeddingService;
import com.rag.learning.demorag.support.HermeticTestProperties;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * SEC-002: with only the explicit {@code dev} profile, the existing diagnostics are available, bound
 * to the loopback listener configured by {@code application-dev.properties}. All dependencies are
 * mocks, so the write route cannot perform a real write.
 */
@SpringBootTest
@AutoConfigureMockMvc
@HermeticTestProperties
@ActiveProfiles("dev")
class DebugEndpointsDevProfileTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private Environment env;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private VectorStore vectorStore;

    @Autowired
    private EmbeddingModel embeddingModel;

    @Autowired
    private EmbeddingService embeddingService;

    @Autowired
    private DataSource dataSource;

    @Test
    void devProfileRegistersTheControllerBehindALoopbackListener() {
        assertThat(env.getActiveProfiles()).containsExactly("dev");
        assertThat(context.getBeanNamesForType(DebugController.class)).hasSize(1);
        assertThat(env.getProperty("server.address")).isEqualTo("127.0.0.1");
    }

    @Test
    void existingDiagnosticRoutesWorkAgainstMocksOnly() throws Exception {
        mvc.perform(get("/api/debug/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vectorStoreClass").exists());
        mvc.perform(get("/api/debug/search").param("query", "probe"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
        mvc.perform(post("/api/debug/add-test-document"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        verify(vectorStore).similaritySearch(any(SearchRequest.class));
        verify(vectorStore).add(anyList());
        verifyNoInteractions(embeddingModel, embeddingService);
        assertThat(((HikariDataSource) dataSource).getHikariPoolMXBean())
                .as("the mocked vector store means no database connection is ever opened")
                .isNull();
    }
}
