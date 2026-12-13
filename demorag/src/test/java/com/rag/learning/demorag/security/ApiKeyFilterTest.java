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

    /** M3.1: retrieval-only calls embed the query (a provider call), so they are charged like questions. */
    @Test
    void theRetrievalOnlyEndpointIsChargedToTheDailyBudget() throws Exception {
        ApiKeyFilter filter = filter(true, 100, 2);
        assertThat(send(filter, "POST", "/api/rag/v1/retrieve", KEY_A).passed()).isTrue();
        assertThat(send(filter, "GET", "/api/rag/v1/citations/chunk-1", KEY_A).passed()).as("not a provider call").isTrue();
        assertThat(send(filter, "POST", "/api/rag/v1/ask", KEY_A).passed()).isTrue();
        assertThat(send(filter, "POST", "/api/rag/v1/retrieve", KEY_A).status()).isEqualTo(429);
        assertThat(send(filter, "POST", "/api/rag/v1/ask/stream", KEY_A).status()).as("streaming is a question too").isEqualTo(429);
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

    /** REV-G1-01: a non-canonical request target is never exempt, whatever it looks like. */
    @Test
    void nonCanonicalTargetsAreAlwaysAuthenticated() throws Exception {
        ApiKeyFilter filter = filter(true, 1000, 1000);
        for (String path : new String[] {"/%61pi/rag/v1/ask", "/api;x=1/rag/v1/ask", "/%61ctuator/prometheus",
                "/actuator;x=1/prometheus", "/actuator/health/../prometheus", "/actuator/health/%2e%2e/prometheus",
                "/actuator/health;x=1", "/api/rag/v1/health;x=1", "/api/rag/v1/health/../ask", "//api/rag/v1/ask",
                "/index.html;jsessionid=1", "/x/../api/rag/v1/ask", "/./actuator/prometheus", "/a\\b", "/caf\u00e9"}) {
            assertThat(send(filter, "GET", path, null).status()).as(path).isEqualTo(401);
            assertThat(send(filter, "GET", path, KEY_A).passed()).as(path + " with a key").isTrue();
        }
    }

    /** REV-G1-01: only the exact probe paths are exempt, not everything below /actuator/health. */
    @Test
    void onlyTheExactProbePathsAreExempt() throws Exception {
        ApiKeyFilter filter = filter(true, 1000, 1000);
        for (String path : new String[] {"/actuator/health/db", "/actuator/health/liveness/x", "/actuator/healthz",
                "/actuator/health/", "/api/rag/v1/health/", "/api/rag/v1/healthz", "/api", "/actuator"}) {
            assertThat(send(filter, "GET", path, null).status()).as(path).isEqualTo(401);
        }
    }

    /** REV-G1-01: a preflight needs Origin and Access-Control-Request-Method on an OPTIONS request. */
    @Test
    void onlyARealPreflightIsExempt() throws Exception {
        ApiKeyFilter filter = filter(true, 1000, 1000);
        MockHttpServletRequest noOrigin = new MockHttpServletRequest("OPTIONS", "/api/rag/v1/ask");
        noOrigin.addHeader("Access-Control-Request-Method", "POST");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(noOrigin, response, new MockFilterChain());
        assertThat(response.getStatus()).isEqualTo(401);
        MockHttpServletRequest getWithPreflightHeaders = new MockHttpServletRequest("GET", "/actuator/prometheus");
        getWithPreflightHeaders.addHeader("Origin", "http://localhost:4200");
        getWithPreflightHeaders.addHeader("Access-Control-Request-Method", "GET");
        response = new MockHttpServletResponse();
        filter.doFilter(getWithPreflightHeaders, response, new MockFilterChain());
        assertThat(response.getStatus()).isEqualTo(401);
        MockHttpServletRequest nonCanonicalPreflight = new MockHttpServletRequest("OPTIONS", "/actuator;x=1/prometheus");
        nonCanonicalPreflight.addHeader("Origin", "http://localhost:4200");
        nonCanonicalPreflight.addHeader("Access-Control-Request-Method", "GET");
        response = new MockHttpServletResponse();
        filter.doFilter(nonCanonicalPreflight, response, new MockFilterChain());
        assertThat(response.getStatus()).isEqualTo(401);
    }

    /** REV-G1-01/04: a non-canonical target is charged to the question budget (Spring routes %61sk to ask). */
    @Test
    void nonCanonicalTargetsAreChargedToTheQuestionBudget() throws Exception {
        ApiKeyFilter filter = filter(true, 1000, 2);
        assertThat(send(filter, "GET", "/api/rag/v1/%61sk", KEY_A).passed()).isTrue();
        assertThat(send(filter, "GET", "/api/rag;v=1/v1/ask", KEY_A).passed()).isTrue();
        Outcome over = send(filter, "GET", "/api/rag/v1/ask", KEY_A);
        assertThat(over.status()).isEqualTo(429);
        assertThat(over.response().getContentAsString()).contains("CALL_BUDGET_EXHAUSTED");
        assertThat(send(filter, "GET", "/api/rag/v1/health", KEY_A).passed()).as("a probe is not charged").isTrue();
    }

    /** REV-G1-01: the context path is excluded, and a non-canonical context path is never exempt. */
    @Test
    void theContextPathIsStrippedAndMustBeCanonicalForAnExemption() throws Exception {
        ApiKeyFilter filter = filter(true, 1000, 1000);
        MockHttpServletRequest probe = new MockHttpServletRequest("GET", "/rag/actuator/health/liveness");
        probe.setContextPath("/rag");
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(probe, new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isNotNull();
        MockHttpServletRequest encodedContext = new MockHttpServletRequest("GET", "/r%61g/actuator/health/liveness");
        encodedContext.setContextPath("/r%61g");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(encodedContext, response, new MockFilterChain());
        assertThat(response.getStatus()).isEqualTo(401);
        MockHttpServletRequest protectedUnderContext = new MockHttpServletRequest("GET", "/rag/api/rag/v1/ask");
        protectedUnderContext.setContextPath("/rag");
        response = new MockHttpServletResponse();
        filter.doFilter(protectedUnderContext, response, new MockFilterChain());
        assertThat(response.getStatus()).isEqualTo(401);
    }

    /** REV-G1-01: the protected prefixes follow the DispatcherServlet path and the actuator base path. */
    @Test
    void theProtectedPrefixesFollowTheConfiguredPaths() throws Exception {
        ApiSecurityProperties p = new ApiSecurityProperties();
        p.setApiKeys(List.of(KEY_A));
        ApiKeyFilter filter = new ApiKeyFilter(p, Clock.systemUTC(), (code, client) -> { }, "/svc/", "manage/");
        assertThat(send(filter, "GET", "/svc/api/rag/v1/ask", null).status()).isEqualTo(401);
        assertThat(send(filter, "GET", "/svc/manage/prometheus", null).status()).isEqualTo(401);
        assertThat(send(filter, "GET", "/svc/manage", null).status()).isEqualTo(401);
        assertThat(send(filter, "GET", "/svc/manage/health/readiness", null).passed()).isTrue();
        assertThat(send(filter, "GET", "/svc/api/rag/v1/health", null).passed()).isTrue();
        assertThat(send(filter, "GET", "/svc/actuator-like/other", null).passed()).as("outside both").isTrue();
        ApiKeyFilter rootActuator = new ApiKeyFilter(p, Clock.systemUTC(), (code, client) -> { }, "/", "/");
        assertThat(send(rootActuator, "GET", "/prometheus", null).status()).as("actuator at the root").isEqualTo(401);
        assertThat(send(rootActuator, "GET", "/health/liveness", null).passed()).isTrue();
    }

    /** REV-G1-04: a clock that steps back across 00:00 UTC does not open a fresh daily budget. */
    @Test
    void aClockSteppingBackDoesNotResetTheBudgetOrTheRateLimit() throws Exception {
        now.set(Instant.parse("2026-12-12T00:00:01Z"));
        ApiKeyFilter rateLimited = filter(true, 2, 1000);
        assertThat(send(rateLimited, "GET", "/api/rag/v1/health-like", KEY_A).passed()).isTrue();
        assertThat(send(rateLimited, "GET", "/api/rag/v1/health-like", KEY_A).passed()).isTrue();
        now.set(Instant.parse("2026-12-11T23:59:59Z"));
        Outcome limited = send(rateLimited, "GET", "/api/rag/v1/health-like", KEY_A);
        assertThat(limited.status()).isEqualTo(429);
        assertThat(limited.response().getContentAsString()).contains("RATE_LIMITED");

        now.set(Instant.parse("2026-12-12T00:00:01Z"));
        ApiKeyFilter budgeted = filter(true, 1000, 2);
        assertThat(send(budgeted, "GET", "/api/rag/v1/ask", KEY_A).passed()).isTrue();
        assertThat(send(budgeted, "GET", "/api/rag/v1/ask", KEY_A).passed()).isTrue();
        now.set(Instant.parse("2026-12-11T23:58:30Z"));
        Outcome back = send(budgeted, "GET", "/api/rag/v1/ask", KEY_A);
        assertThat(back.status()).isEqualTo(429);
        assertThat(back.response().getContentAsString()).contains("CALL_BUDGET_EXHAUSTED");
        assertThat(back.response().getHeader("Retry-After")).isNotNull();
    }

    /** REV-G1-04: concurrent requests never admit more than the budget (no lost update). */
    @Test
    void concurrentQuestionCallsNeverExceedTheBudget() throws Exception {
        ApiKeyFilter filter = filter(true, 100_000, 50);
        int threads = 16;
        int perThread = 25;
        java.util.concurrent.atomic.AtomicInteger admitted = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(threads)) {
            List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < threads; t++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    for (int i = 0; i < perThread; i++) {
                        if (send(filter, "GET", "/api/rag/v1/ask", KEY_A).passed()) {
                            admitted.incrementAndGet();
                        }
                    }
                    return null;
                }));
            }
            start.countDown();
            for (var f : futures) {
                f.get();
            }
        }
        assertThat(admitted.get()).isEqualTo(50);
    }

    @Test
    void withAuthenticationDisabledTheLimitsStillApplyToOneAnonymousClient() throws Exception {
        ApiKeyFilter filter = filter(false, 1, 100);
        assertThat(send(filter, "GET", "/api/rag/v1/ask", null).passed()).isTrue();
        assertThat(send(filter, "GET", "/api/rag/v1/ask", "anything").status()).isEqualTo(429);
        assertThat(rejections).containsExactly("RATE_LIMITED:anonymous");
    }
}
