package com.rag.learning.demorag.security;

import com.rag.learning.demorag.config.ApiKeyFilter;
import com.rag.learning.demorag.config.ApiSecurityProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of the API-key filter (M1.4, SEC-001, HD-11a, AC-M1.4-02) with a controllable clock: 401 for a
 * missing or wrong key, constant-time multi-key matching, per-key rate limit and daily budget with 429 and
 * Retry-After, window resets, unprotected probes and preflights, and limits that still apply when the dev
 * profile disables authentication.
 */
class ApiKeyFilterTest {

    static final String KEY_A = "test-key-a-0123456789-abcdefghij";
    static final String KEY_B = "test-key-b-0123456789-abcdefghij";

    final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-11T10:00:05Z"));
    final List<String> rejections = new ArrayList<>();

    ApiKeyFilter filter(boolean enabled, int perMinute, int perDay) {
        ApiSecurityProperties p = new ApiSecurityProperties();
        p.setEnabled(enabled);
        p.setApiKeys(List.of(KEY_A, " " + KEY_B + " "));
        p.getRateLimit().setRequestsPerMinute(perMinute);
        p.setDailyCallBudget(perDay);
        Clock clock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now.get();
            }
        };
        return new ApiKeyFilter(p, clock, (code, client) -> rejections.add(code + ":" + client));
    }

    record Outcome(int status, boolean passed, MockHttpServletResponse response) {
    }

    static Outcome send(ApiKeyFilter filter, String method, String path, String key) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        if (key != null) {
            request.addHeader(ApiKeyFilter.HEADER, key);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        return new Outcome(response.getStatus(), chain.getRequest() != null, response);
    }

    @Test
    void aMissingOrWrongKeyIsUnauthorizedWithAProblemDetail() throws Exception {
        ApiKeyFilter filter = filter(true, 100, 100);
        for (String key : new String[] {null, "", "wrong", KEY_A + "x", KEY_A.substring(1), KEY_A.toUpperCase()}) {
            Outcome o = send(filter, "GET", "/api/rag/v1/ask", key);
            assertThat(o.status()).as(String.valueOf(key)).isEqualTo(401);
            assertThat(o.passed()).isFalse();
            assertThat(o.response().getHeader("WWW-Authenticate")).startsWith("ApiKey");
            assertThat(o.response().getContentType()).startsWith("application/problem+json");
            assertThat(o.response().getContentAsString()).contains("\"errorCode\":\"UNAUTHORIZED\"", "\"status\":401")
                    .doesNotContain(KEY_A);
        }
        assertThat(rejections).allMatch(r -> r.startsWith("UNAUTHORIZED:"));
    }

    @Test
    void everyConfiguredKeyIsAcceptedAndIdentifiedOnlyByAFingerprint() throws Exception {
        ApiKeyFilter filter = filter(true, 100, 100);
        assertThat(send(filter, "POST", "/api/rag/v1/ask", KEY_A).passed()).isTrue();
        assertThat(send(filter, "POST", "/api/rag/v1/ask", KEY_B).passed()).as("trimmed configured key").isTrue();
        // Constant-time matching scans every key; the identity is a short hash, never the key.
        ApiKeyFilter f = filter(true, 1, 100);
        send(f, "GET", "/api/rag/v1/ask", KEY_A);
        send(f, "GET", "/api/rag/v1/ask", KEY_A);
        assertThat(rejections).singleElement().satisfies(r -> assertThat(r).matches("RATE_LIMITED:key-[0-9a-f]{8}"));
    }

    @Test
    void theRateLimitIsPerKeyAndResetsEveryMinute() throws Exception {
        ApiKeyFilter filter = filter(true, 2, 100);
        assertThat(send(filter, "GET", "/api/rag/v1/health-free-path-not-protected", null).status()).isEqualTo(401);
        assertThat(send(filter, "GET", "/api/rag/v1/ask", KEY_A).passed()).isTrue();
        assertThat(send(filter, "GET", "/api/rag/v1/ask", KEY_A).passed()).isTrue();
        Outcome third = send(filter, "GET", "/api/rag/v1/ask", KEY_A);
        assertThat(third.status()).isEqualTo(429);
        assertThat(third.response().getContentAsString()).contains("\"errorCode\":\"RATE_LIMITED\"");
        assertThat(third.response().getHeader("Retry-After")).isEqualTo("55");
        assertThat(send(filter, "GET", "/api/rag/v1/ask", KEY_B).passed()).as("another key has its own limit").isTrue();
        now.set(now.get().plusSeconds(60));
        assertThat(send(filter, "GET", "/api/rag/v1/ask", KEY_A).passed()).as("next minute").isTrue();
    }

    @Test
    void theDailyBudgetCountsQuestionCallsPerKeyAndResetsAtMidnightUtc() throws Exception {
        ApiKeyFilter filter = filter(true, 100, 2);
        assertThat(send(filter, "GET", "/api/rag/v1/ask", KEY_A).passed()).isTrue();
        assertThat(send(filter, "POST", "/api/rag/v1/ask-enhanced", KEY_A).passed()).isTrue();
        Outcome over = send(filter, "GET", "/api/rag/v1/ask", KEY_A);
        assertThat(over.status()).isEqualTo(429);
        assertThat(over.response().getContentAsString()).contains("\"errorCode\":\"CALL_BUDGET_EXHAUSTED\"");
        // 10:00:05 to midnight UTC
        assertThat(over.response().getHeader("Retry-After")).isEqualTo(String.valueOf(14 * 3600 - 5));
        assertThat(send(filter, "GET", "/actuator/prometheus", KEY_A).passed()).as("not a question call").isTrue();
        now.set(Instant.parse("2026-12-12T00:00:00Z"));
        assertThat(send(filter, "GET", "/api/rag/v1/ask", KEY_A).passed()).isTrue();
    }

    @Test
    void probesAndPreflightsAreNotProtectedButTheMetricsEndpointIs() throws Exception {
        ApiKeyFilter filter = filter(true, 100, 100);
        for (String probe : new String[] {"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness",
                "/api/rag/v1/health"}) {
            assertThat(send(filter, "GET", probe, null).passed()).as(probe).isTrue();
        }
        MockHttpServletRequest preflight = new MockHttpServletRequest("OPTIONS", "/api/rag/v1/ask");
        preflight.addHeader("Origin", "http://localhost:4200");
        preflight.addHeader("Access-Control-Request-Method", "POST");
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(preflight, new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isNotNull();
        assertThat(send(filter, "OPTIONS", "/api/rag/v1/ask", null).status()).as("a bare OPTIONS is not a preflight")
                .isEqualTo(401);
        assertThat(send(filter, "GET", "/actuator/prometheus", null).status()).isEqualTo(401);
        assertThat(send(filter, "GET", "/actuator", null).status()).isEqualTo(401);
        assertThat(send(filter, "GET", "/index.html", null).passed()).as("outside /api and /actuator").isTrue();
    }

    @Test
    void withAuthenticationDisabledTheLimitsStillApplyToOneAnonymousClient() throws Exception {
        ApiKeyFilter filter = filter(false, 1, 100);
        assertThat(send(filter, "GET", "/api/rag/v1/ask", null).passed()).isTrue();
        assertThat(send(filter, "GET", "/api/rag/v1/ask", "anything").status()).isEqualTo(429);
        assertThat(rejections).containsExactly("RATE_LIMITED:anonymous");
    }
}
