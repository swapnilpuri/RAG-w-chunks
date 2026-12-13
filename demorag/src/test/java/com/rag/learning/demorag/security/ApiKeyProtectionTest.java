package com.rag.learning.demorag.security;

import com.rag.learning.demorag.support.RagQueryMatchers;
import com.rag.learning.demorag.api.RagStatus;
import com.rag.learning.demorag.service.RagAnswer;
import com.rag.learning.demorag.service.RagService;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * AC-M1.4-02 through the real servlet filter chain: with security enabled (the production default, restored
 * here over the hermetic override), an unauthenticated question is 401 and never reaches the service; a valid
 * key is answered; the health probes stay open; the Prometheus endpoint needs a key.
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "rag.security.enabled=true",
        "rag.security.api-keys=" + ApiKeyProtectionTest.KEY + ",another-valid-key-0123456789",
        "rag.security.rate-limit.requests-per-minute=1000",
        "rag.security.daily-call-budget=1000"})
class ApiKeyProtectionTest {

    static final String KEY = "spring-test-key-0123456789-abcdef";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    RagService ragService;

    @Test
    void anUnauthenticatedQuestionIs401AndNeverReachesTheService() throws Exception {
        mvc.perform(get("/api/rag/v1/ask").param("query", "q"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "ApiKey header=\"X-API-Key\""))
                .andExpect(header().exists("X-Correlation-Id"))
                .andExpect(jsonPath("$.errorCode").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
        mvc.perform(post("/api/rag/v1/ask").contentType("application/json").content("{\"query\":\"q\"}")
                        .header("X-API-Key", "not-a-configured-key-0123456789"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/rag/v1/ask-enhanced").param("query", "q")).andExpect(status().isUnauthorized());
        verify(ragService, never()).answer(RagQueryMatchers.anyQuery());
    }

    @Test
    void aValidKeyIsAnswered() throws Exception {
        when(ragService.answer(RagQueryMatchers.query("q"))).thenReturn(new RagAnswer(RagStatus.NO_EVIDENCE, "none", "basic-v1", List.of(),
                null, null));
        mvc.perform(get("/api/rag/v1/ask").param("query", "q").header("X-API-Key", KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NO_EVIDENCE"));
    }

    @Test
    void healthProbesAreOpenAndMetricsNeedAKey() throws Exception {
        mvc.perform(get("/api/rag/v1/health")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/prometheus").header("X-API-Key", KEY)).andExpect(status().isOk());
    }
}
