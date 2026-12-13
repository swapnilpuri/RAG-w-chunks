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

import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** AC-M1.4-02: the per-key rate limit answers 429 RATE_LIMITED with Retry-After through the real filter chain. */
@HermeticSpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "rag.security.enabled=true",
        "rag.security.api-keys=" + ApiRateLimitTest.KEY,
        "rag.security.rate-limit.requests-per-minute=2"})
class ApiRateLimitTest {

    static final String KEY = "rate-limit-test-key-0123456789-ab";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    RagService ragService;

    @Test
    void theThirdRequestInAMinuteIsRateLimited() throws Exception {
        when(ragService.answer(RagQueryMatchers.query("q"))).thenReturn(new RagAnswer(RagStatus.NO_EVIDENCE, "none", "basic-v1", List.of(),
                null, null));
        int ok = 0;
        int limited = 0;
        // Three requests within one minute window; at a minute boundary the window may reset once, so allow
        // for one extra request before requiring the 429.
        for (int i = 0; i < 4 && limited == 0; i++) {
            int code = mvc.perform(get("/api/rag/v1/ask").param("query", "q").header("X-API-Key", KEY))
                    .andReturn().getResponse().getStatus();
            if (code == 200) {
                ok++;
            } else if (code == 429) {
                limited++;
                mvc.perform(get("/api/rag/v1/ask").param("query", "q").header("X-API-Key", KEY))
                        .andExpect(status().isTooManyRequests())
                        .andExpect(header().exists("Retry-After"))
                        .andExpect(jsonPath("$.errorCode").value("RATE_LIMITED"));
            }
        }
        org.assertj.core.api.Assertions.assertThat(limited).isEqualTo(1);
        verify(ragService, times(ok)).answer(RagQueryMatchers.query("q"));
    }
}
