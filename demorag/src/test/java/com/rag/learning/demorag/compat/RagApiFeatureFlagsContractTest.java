package com.rag.learning.demorag.compat;

import com.rag.learning.demorag.support.RagQueryMatchers;
import com.rag.learning.demorag.service.EnhancedRagService;
import com.rag.learning.demorag.service.RagPipeline;
import com.rag.learning.demorag.service.RagService;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The ask-enhanced {@code features} object reflects the effective configuration (REV-B2B-07, DEF-019): with
 * adjacency disabled, {@code adjacentChunks} (and the deduplication of adjacent chunks) is reported false.
 * The response keeps every field and type of the contract (RagApiContractTest covers the default
 * configuration). The RAG services are mocks: no retrieval, embedding or model call.
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
class RagApiFeatureFlagsContractTest {

    @DynamicPropertySource
    static void adjacencyDisabled(DynamicPropertyRegistry registry) {
        registry.add("rag.retrieval.fetch-adjacent-chunks", () -> "false");
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper jsonMapper;

    @MockitoBean
    private RagService ragService;

    @MockitoBean
    private EnhancedRagService enhancedRagService;

    @Test
    @SuppressWarnings("unchecked")
    void disabledAdjacencyIsReportedAndTheResponseShapeIsUnchanged() throws Exception {
        when(enhancedRagService.answer(RagQueryMatchers.query("hello"))).thenReturn(RagApiContractTest.answered("enhanced answer",
                RagPipeline.Strategy.ENHANCED.id()));
        String json = mvc.perform(get("/api/rag/v1/ask-enhanced").param("query", "hello"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        Map<String, Object> body = jsonMapper.readValue(json, Map.class);

        assertThat(body).containsOnlyKeys(RagApiContractTest.concat(RagApiContractTest.ORIGINAL_FIELDS,
                RagApiContractTest.ADDITIVE_FIELDS, List.of("features")));
        assertThat(body.get("features")).isEqualTo(Map.of(
                "adjacentChunks", false, "contextOptimization", true, "deduplication", false));
    }
}
