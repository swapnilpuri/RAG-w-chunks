package com.rag.learning.demorag.observability;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * AC-M1.4-08 (ARCH-004a) for demorag: liveness is UP independently of the database; readiness is DOWN within
 * 10 s while the database is unreachable (the hermetic datasource can never connect); request count, error
 * count (by outcome and status) and latency (with percentile histogram buckets) are exported at
 * /actuator/prometheus. The database-up readiness case is covered by DemoragDatabaseIT.
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
// The readiness probe really connects. An IP-literal loopback port that refuses connections keeps the
// database unreachable without a name lookup, so the hermetic egress guard stays strict (no allow-list entry).
@TestPropertySource(properties = "spring.datasource.url=jdbc:postgresql://127.0.0.1:1/hermetic_no_database")
class OperationalEndpointsTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    RagService ragService;

    @Test
    void livenessIsUpAndReadinessIsDownWhileTheDatabaseIsUnreachable() throws Exception {
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        long start = System.nanoTime();
        mvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("DOWN"))
                .andExpect(jsonPath("$.components").doesNotExist());
        assertThat((System.nanoTime() - start) / 1_000_000).as("readiness answers DOWN within 10 s").isLessThan(10_000);
    }

    @Test
    void requestErrorAndLatencyMetricsAreExported() throws Exception {
        when(ragService.answer(RagQueryMatchers.query("q"))).thenReturn(new RagAnswer(RagStatus.NO_EVIDENCE, "none", "basic-v1", List.of(),
                null, null));
        mvc.perform(get("/api/rag/v1/ask").param("query", "q")).andExpect(status().isOk());
        mvc.perform(get("/api/rag/v1/ask")).andExpect(status().isBadRequest());
        String metrics = mvc.perform(get("/actuator/prometheus")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(metrics)
                .containsPattern("http_server_requests_seconds_count\\{[^}]*outcome=\"SUCCESS\"[^}]*uri=\"/api/rag/v1/ask\"[^}]*\\} 1")
                .containsPattern("http_server_requests_seconds_count\\{[^}]*outcome=\"CLIENT_ERROR\"[^}]*status=\"400\"[^}]*uri=\"/api/rag/v1/ask\"")
                .containsPattern("http_server_requests_seconds_bucket\\{[^}]*uri=\"/api/rag/v1/ask\"")
                .contains("http_server_requests_seconds_sum");
    }
}
