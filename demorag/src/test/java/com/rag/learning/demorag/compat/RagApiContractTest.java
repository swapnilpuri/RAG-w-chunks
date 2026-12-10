package com.rag.learning.demorag.compat;

import com.rag.learning.demorag.service.EnhancedRagService;
import com.rag.learning.demorag.service.RagService;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * SEC-004a (CP-2A-03): the existing /api/rag/v1 contract (HD-06: existing fields and POST {query} stay
 * compatible) is unchanged by Spring Boot 4, Spring Framework 7 and Jackson 3: paths, methods, status
 * codes, field names, value types, the default GET query, the string-or-boolean {@code enhanced} flag, the
 * error bodies and the CORS rule for the Angular client.
 *
 * <p>This pins today's behaviour only. It is not the DEF-019 typed-DTO work, and the HD-06 behaviour changes
 * (classified errors, abstention, 400 for a missing GET query) are deliberately not introduced here. The
 * RAG services are mocks, so no retrieval, embedding or model call happens.
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
class RagApiContractTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper jsonMapper;

    @MockitoBean
    private RagService ragService;

    @MockitoBean
    private EnhancedRagService enhancedRagService;

    @Test
    void getAskReturnsTheFourBasicFields() throws Exception {
        when(ragService.generateResponse("hello")).thenReturn("basic answer");
        Map<String, Object> body = json(mvc.perform(get("/api/rag/v1/ask").param("query", "hello"))
                .andExpect(status().isOk()).andReturn());
        assertThat(body).containsOnlyKeys("query", "response", "processingTimeMs", "service");
        assertThat(body).containsEntry("query", "hello").containsEntry("response", "basic answer")
                .containsEntry("service", "basic");
        assertThat(body.get("processingTimeMs")).isInstanceOfAny(Integer.class, Long.class);
    }

    @Test
    void getAskWithoutQueryStillUsesTheDefaultQuery() throws Exception {
        when(ragService.generateResponse(anyString())).thenReturn("answer");
        mvc.perform(get("/api/rag/v1/ask")).andExpect(status().isOk());
        verify(ragService).generateResponse("What is RAG?");
    }

    @Test
    void getAskEnhancedAddsTheFeaturesObject() throws Exception {
        when(enhancedRagService.generateResponse("hello")).thenReturn("enhanced answer");
        Map<String, Object> body = json(mvc.perform(get("/api/rag/v1/ask-enhanced").param("query", "hello"))
                .andExpect(status().isOk()).andReturn());
        assertThat(body).containsOnlyKeys("query", "response", "processingTimeMs", "service", "features");
        assertThat(body).containsEntry("service", "enhanced").containsEntry("response", "enhanced answer");
        assertThat(body.get("features")).isEqualTo(Map.of(
                "adjacentChunks", true, "contextOptimization", true, "deduplication", true));
    }

    @Test
    void postAskWithOnlyAQueryIsTheBasicServiceAsUsedByTheAngularClient() throws Exception {
        when(ragService.generateResponse("from the ui")).thenReturn("basic answer");
        Map<String, Object> body = json(mvc.perform(post("/api/rag/v1/ask")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"query\":\"from the ui\"}"))
                .andExpect(status().isOk()).andReturn());
        assertThat(body).containsOnlyKeys("query", "response", "processingTimeMs", "service");
        assertThat(body).containsEntry("service", "basic").containsEntry("response", "basic answer");
        verifyNoInteractions(enhancedRagService);
    }

    @Test
    void postAskAcceptsEnhancedAsAStringAndAsAJsonBoolean() throws Exception {
        when(enhancedRagService.generateResponse("q")).thenReturn("enhanced answer");
        for (String enhanced : new String[] {"\"true\"", "true"}) {
            Map<String, Object> body = json(mvc.perform(post("/api/rag/v1/ask")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"query\":\"q\",\"enhanced\":" + enhanced + "}"))
                    .andExpect(status().isOk()).andReturn());
            assertThat(body).as("enhanced=%s", enhanced)
                    .containsOnlyKeys("query", "response", "processingTimeMs", "service")
                    .containsEntry("service", "enhanced").containsEntry("response", "enhanced answer");
        }
    }

    @Test
    void postAskWithAnEmptyQueryIsRejectedWithTheExistingBody() throws Exception {
        Map<String, Object> body = json(mvc.perform(post("/api/rag/v1/ask")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"query\":\"\"}"))
                .andExpect(status().isBadRequest()).andReturn());
        assertThat(body).isEqualTo(Map.of("error", "Query cannot be empty"));
        verifyNoInteractions(ragService, enhancedRagService);
    }

    @Test
    void aServiceFailureKeepsTheExisting500Body() throws Exception {
        when(ragService.generateResponse("q")).thenThrow(new IllegalStateException("boom"));
        Map<String, Object> body = json(mvc.perform(get("/api/rag/v1/ask").param("query", "q"))
                .andExpect(status().isInternalServerError()).andReturn());
        assertThat(body).isEqualTo(Map.of("error", "Failed to process query", "message", "boom"));
    }

    @Test
    void malformedJsonIsStillABadRequest() throws Exception {
        mvc.perform(post("/api/rag/v1/ask").contentType(MediaType.APPLICATION_JSON).content("{\"query\":"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(ragService, enhancedRagService);
    }

    @Test
    void healthKeepsItsFieldsAndTypes() throws Exception {
        Map<String, Object> body = json(mvc.perform(get("/api/rag/v1/health"))
                .andExpect(status().isOk()).andReturn());
        assertThat(body).isEqualTo(Map.of(
                "status", "UP", "service", "RAG", "chunkedMode", true, "enhancedAvailable", true));
    }

    @Test
    void corsStillAllowsOnlyTheAngularDevServerToPostAsk() throws Exception {
        mvc.perform(options("/api/rag/v1/ask")
                        .header("Origin", "http://localhost:4200")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
        mvc.perform(options("/api/rag/v1/ask")
                        .header("Origin", "http://evil.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> json(MvcResult result) throws Exception {
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_JSON_VALUE);
        return jsonMapper.readValue(result.getResponse().getContentAsString(), Map.class);
    }
}
