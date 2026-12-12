package com.rag.learning.demorag.observability;

import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.api.RagStatus;
import com.rag.learning.demorag.service.RagAnswer;
import com.rag.learning.demorag.service.RagQuery;
import com.rag.learning.demorag.service.RagService;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import com.rag.learning.demorag.support.RagQueryMatchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * AC-M3.1-02 (ADR-0006 §1): the query meters are exported at /actuator/prometheus. Latency has histogram
 * buckets by strategy and status (P50/P95/P99 via histogram_quantile), failures are counted by error code (the error class), and the
 * pipeline stages have their own latency. Tag values never contain request content. The RAG service is a mock
 * that records two stages, so no retrieval or model call happens.
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
class QueryMetricsExportTest {

    static final String SECRET = "query-text-that-must-not-become-a-tag";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    RagService ragService;

    @Test
    void latencyPercentilesErrorClassesAndStagesAreExported() throws Exception {
        when(ragService.answer(RagQueryMatchers.query(SECRET))).thenAnswer(invocation -> {
            RagQuery query = invocation.getArgument(0);
            long t = System.nanoTime();
            query.recorder().step("embed", t, Map.of());
            query.recorder().step("retrieve", t, Map.of());
            return new RagAnswer(RagStatus.ANSWERED, "answer", "basic-v1", List.of(), null, null);
        });
        when(ragService.answer(RagQueryMatchers.query("slow"))).thenThrow(
                new RagPipelineException(RagErrorCode.PROVIDER_TIMEOUT, "The provider timed out."));
        when(ragService.answer(RagQueryMatchers.query("boom"))).thenThrow(new IllegalStateException("unexpected"));

        mvc.perform(get("/api/rag/v1/ask").param("query", SECRET)).andExpect(status().isOk());
        mvc.perform(get("/api/rag/v1/ask").param("query", "slow")).andExpect(status().isGatewayTimeout());
        mvc.perform(get("/api/rag/v1/ask").param("query", "boom")).andExpect(status().isInternalServerError());

        String metrics = mvc.perform(get("/actuator/prometheus")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(metrics)
                .containsPattern("rag_query_requests_total\\{[^}]*strategy=\"basic\"[^}]*\\} 3")
                .containsPattern("rag_query_latency_seconds_bucket\\{(?=[^}]*status=\"ANSWERED\")(?=[^}]*strategy=\"basic\")(?=[^}]*le=\"\\+Inf\")[^}]*\\} 1")
                .containsPattern("rag_query_latency_seconds_bucket\\{[^}]*status=\"ERROR\"")
                .containsPattern("rag_query_errors_total\\{[^}]*errorCode=\"PROVIDER_TIMEOUT\"[^}]*\\} 1")
                .containsPattern("rag_query_errors_total\\{[^}]*errorCode=\"INTERNAL_ERROR\"[^}]*\\} 1")
                .containsPattern("rag_query_stage_latency_seconds_count\\{[^}]*stage=\"embed\"[^}]*\\} 1")
                .containsPattern("rag_query_stage_latency_seconds_count\\{[^}]*stage=\"retrieve\"[^}]*\\} 1")
                .containsPattern("rag_query_stage_latency_seconds_bucket\\{[^}]*stage=\"embed\"")
                .doesNotContain(SECRET);
    }
}
