package com.rag.learning.demorag.security;

import com.rag.learning.demorag.support.RagQueryMatchers;
import com.rag.learning.demorag.api.RagStatus;
import com.rag.learning.demorag.service.EnhancedRagService;
import com.rag.learning.demorag.service.RagAnswer;
import com.rag.learning.demorag.service.RagService;
import com.rag.learning.demorag.support.HermeticTestProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * REV-G1-01: the API-key filter against the path forms a real container and Spring MVC accept (M1.4, SEC-001,
 * AC-M1.4-02). Unlike the MockMvc tests, these requests go through an embedded Tomcat on a loopback port, written
 * byte for byte on a socket so that no client library normalizes the request target first.
 *
 * <p>Every alternative representation of a protected path (percent-encoding, path parameters, dot segments,
 * duplicate separators, encoded separators, backslashes, a trailing slash, a context path, a health-probe prefix)
 * must either be refused by the container (400) or reach the filter as protected (401 without a key). None may
 * reach a controller or an actuator endpoint without a key. The positive controls show that the same forms do
 * reach the service when a valid key is sent, so the negative assertions are not vacuous.
 */
class ApiPathNormalizationEmbeddedServerTest {

    static final String KEY = "embedded-server-test-key-0123456789";

    /**
     * Alternative forms that Tomcat and Spring MVC (Boot 4.1.3) route to RagController#askDocument. Before
     * REV-G1-01, the first, third and fourth were answered without a key, and none was charged to the daily
     * question budget.
     */
    static final List<String> ROUTED_ALTERNATIVES = List.of(
            "/%61pi/rag/v1/ask?query=q",
            "/api/rag/v1/%61sk?query=q",
            "/api;x=1/rag/v1/ask?query=q",
            "/api;jsessionid=0123/rag/v1/ask?query=q",
            "/api/rag;v=1/v1/ask?query=q");

    static String request(int port, String method, String target, String... headers) throws IOException {
        StringBuilder head = new StringBuilder(method).append(' ').append(target).append(" HTTP/1.1\r\n")
                .append("Host: localhost:").append(port).append("\r\n").append("Connection: close\r\n");
        for (String header : headers) {
            head.append(header).append("\r\n");
        }
        head.append("\r\n");
        try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
            socket.setSoTimeout(10_000);
            OutputStream out = socket.getOutputStream();
            out.write(head.toString().getBytes(StandardCharsets.ISO_8859_1));
            out.flush();
            InputStream in = socket.getInputStream();
            ByteArrayOutputStream response = new ByteArrayOutputStream();
            in.transferTo(response);
            return response.toString(StandardCharsets.UTF_8);
        }
    }

    static int status(String response) {
        assertThat(response).as("an HTTP response").startsWith("HTTP/1.1 ");
        return Integer.parseInt(response.substring(9, 12));
    }

    /** A refusal: rejected by the container (400) or by the API-key filter (401), never served. */
    static void assertRefused(String target, String response) {
        assertThat(status(response)).as("status of %s", target).isIn(400, 401);
        assertThat(response).as("body of %s", target).doesNotContain("NO_EVIDENCE").doesNotContain("# HELP");
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    @ActiveProfiles("test")
    @HermeticTestProperties
    @TestPropertySource(properties = {
            "rag.security.enabled=true",
            "rag.security.api-keys=" + KEY,
            "rag.security.rate-limit.requests-per-minute=100000",
            "rag.security.daily-call-budget=100000",
            "rag.cors.allowed-origins=https://rag.example.org"})
    class WithoutContextPath {

        @LocalServerPort
        int port;

        @MockitoBean
        RagService ragService;

        @MockitoBean
        EnhancedRagService enhancedRagService;

        @BeforeEach
        void answer() {
            when(ragService.answer(RagQueryMatchers.anyQuery())).thenReturn(new RagAnswer(RagStatus.NO_EVIDENCE, "none", "basic-v1",
                    List.of(), null, null));
            clearInvocations(ragService);
        }

        @Test
        void theCanonicalProtectedPathNeedsAKey() throws IOException {
            assertRefused("/api/rag/v1/ask", request(port, "GET", "/api/rag/v1/ask?query=q"));
            assertThat(status(request(port, "GET", "/api/rag/v1/ask?query=q", "X-API-Key: " + KEY))).isEqualTo(200);
        }

        @Test
        void alternativeRepresentationsOfTheQuestionEndpointNeedAKey() throws IOException {
            for (String target : ROUTED_ALTERNATIVES) {
                assertRefused(target, request(port, "GET", target));
            }
            verifyNoInteractions(ragService, enhancedRagService);
        }

        /** Positive control: the same request targets are routed to the controller, so the refusals above count. */
        @Test
        void theAlternativeRepresentationsReachTheControllerWithAKey() throws IOException {
            for (String target : ROUTED_ALTERNATIVES) {
                String response = request(port, "GET", target, "X-API-Key: " + KEY);
                assertThat(status(response)).as("status of %s", target).isEqualTo(200);
                assertThat(response).contains("NO_EVIDENCE");
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "/./api/rag/v1/ask?query=q",
                "/x/../api/rag/v1/ask?query=q",
                "/api/rag/v1/health/../ask?query=q",
                "/api/rag/v1/./ask?query=q",
                "//api/rag/v1/ask?query=q",
                "/api//rag/v1/ask?query=q",
                "/api/rag/v1/ask/?query=q",
                "/api%2Frag/v1/ask?query=q",
                "/api%2frag%2fv1%2fask?query=q",
                "/api%5Crag/v1/ask?query=q",
                "/api/rag/v1/ask%00?query=q",
                "/api/rag/v1/ask%3Bx=1?query=q",
                "/api/rag/v1/%2e%2e/v1/ask?query=q",
                "/x/%2e%2e/api/rag/v1/ask?query=q",
                "/API/rag/v1/ask?query=q",
                "/api/debug/config",
                "/api/anything-else"})
        void otherFormsAreRefusedOrNotRouted(String target) throws IOException {
            int status = status(request(port, "GET", target));
            assertThat(status).as("status of %s", target).isIn(400, 401, 404);
            verifyNoInteractions(ragService, enhancedRagService);
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "/actuator/prometheus",
                "/actuator",
                "/actuator/",
                "/%61ctuator/prometheus",
                "/actuator/%70rometheus",
                "/actuator;x=1/prometheus",
                "/actuator/prometheus;x=1",
                "/actuator/health/../prometheus",
                "/actuator/health/./../prometheus",
                "/actuator/health/%2e%2e/prometheus",
                "/actuator/health;x=1/../prometheus",
                "/actuator/health/..;/prometheus",
                "/api/rag/v1/health/../../../actuator/prometheus",
                "//actuator/prometheus",
                "/actuator//prometheus"})
        void actuatorEndpointsOtherThanTheProbesNeedAKey(String target) throws IOException {
            String response = request(port, "GET", target);
            assertThat(status(response)).as("status of %s", target).isIn(400, 401, 404);
            assertThat(response).as("body of %s", target).doesNotContain("# HELP").doesNotContain("_links");
        }

        @Test
        void thePrometheusEndpointIsServedWithAKey() throws IOException {
            String response = request(port, "GET", "/actuator/prometheus", "X-API-Key: " + KEY);
            assertThat(status(response)).isEqualTo(200);
            assertThat(response).contains("# HELP");
        }

        @Test
        void theExactHealthProbesStayOpen() throws IOException {
            assertThat(status(request(port, "GET", "/api/rag/v1/health"))).isEqualTo(200);
            assertThat(status(request(port, "GET", "/actuator/health/liveness"))).isEqualTo(200);
        }

        @Test
        void aCorsPreflightIsAnsweredWithoutAKeyAndNeverReachesTheController() throws IOException {
            String allowed = request(port, "OPTIONS", "/api/rag/v1/ask", "Origin: https://rag.example.org",
                    "Access-Control-Request-Method: POST");
            assertThat(status(allowed)).isEqualTo(200);
            assertThat(allowed).contains("Access-Control-Allow-Origin: https://rag.example.org");
            String other = request(port, "OPTIONS", "/api/rag/v1/ask", "Origin: http://evil.example",
                    "Access-Control-Request-Method: POST");
            assertThat(status(other)).isEqualTo(403);
            assertThat(other).doesNotContain("Access-Control-Allow-Origin");
            verifyNoInteractions(ragService, enhancedRagService);
        }

        /** Without an Origin it is not a CORS preflight (Spring's own definition), so it is authenticated. */
        @Test
        void anOptionsRequestThatIsNotAPreflightNeedsAKey() throws IOException {
            assertThat(status(request(port, "OPTIONS", "/api/rag/v1/ask", "Access-Control-Request-Method: POST")))
                    .isEqualTo(401);
            assertThat(status(request(port, "OPTIONS", "/actuator/prometheus", "Access-Control-Request-Method: GET")))
                    .isEqualTo(401);
        }

        /** A preflight header on a non-OPTIONS request exempts nothing. */
        @Test
        void preflightHeadersOnAnotherMethodExemptNothing() throws IOException {
            assertThat(status(request(port, "GET", "/api/rag/v1/ask?query=q", "Origin: https://rag.example.org",
                    "Access-Control-Request-Method: GET"))).isEqualTo(401);
            verifyNoInteractions(ragService, enhancedRagService);
        }

        /** A preflight on a non-canonical target is not exempt either: it is authenticated. */
        @Test
        void aPreflightOnAnAlternativeRepresentationNeedsAKey() throws IOException {
            String response = request(port, "OPTIONS", "/actuator;x=1/prometheus", "Origin: https://rag.example.org",
                    "Access-Control-Request-Method: GET");
            assertThat(status(response)).isIn(400, 401);
            assertThat(response).doesNotContain("# HELP");
        }
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    @ActiveProfiles("test")
    @HermeticTestProperties
    @TestPropertySource(properties = {
            "server.servlet.context-path=/rag",
            "rag.security.enabled=true",
            "rag.security.api-keys=" + KEY,
            "rag.security.rate-limit.requests-per-minute=100000",
            "rag.security.daily-call-budget=100000"})
    class WithContextPath {

        @LocalServerPort
        int port;

        @MockitoBean
        RagService ragService;

        @MockitoBean
        EnhancedRagService enhancedRagService;

        @BeforeEach
        void answer() {
            when(ragService.answer(RagQueryMatchers.anyQuery())).thenReturn(new RagAnswer(RagStatus.NO_EVIDENCE, "none", "basic-v1",
                    List.of(), null, null));
            clearInvocations(ragService);
        }

        @Test
        void protectedPathsUnderTheContextPathNeedAKey() throws IOException {
            for (String target : List.of("/rag/api/rag/v1/ask?query=q", "/r%61g/api/rag/v1/ask?query=q",
                    "/rag;x=1/api/rag/v1/ask?query=q", "/rag/%61pi/rag/v1/ask?query=q",
                    "/rag/api;x=1/rag/v1/ask?query=q", "/rag/./api/rag/v1/ask?query=q",
                    "/rag/actuator/health/../prometheus", "/r%61g/actuator/prometheus",
                    "/rag/actuator/prometheus")) {
                String response = request(port, "GET", target);
                assertThat(status(response)).as("status of %s", target).isIn(400, 401, 404);
                assertThat(response).as("body of %s", target).doesNotContain("NO_EVIDENCE").doesNotContain("# HELP");
            }
            verifyNoInteractions(ragService, enhancedRagService);
        }

        @Test
        void theContextPathIsHonoured() throws IOException {
            assertThat(status(request(port, "GET", "/rag/api/rag/v1/ask?query=q", "X-API-Key: " + KEY)))
                    .isEqualTo(200);
            assertThat(status(request(port, "GET", "/rag/api/rag/v1/health"))).isEqualTo(200);
            assertThat(status(request(port, "GET", "/rag/actuator/health/liveness"))).isEqualTo(200);
        }
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    @ActiveProfiles("test")
    @HermeticTestProperties
    @TestPropertySource(properties = {
            "rag.security.enabled=true",
            "rag.security.api-keys=" + KEY,
            "rag.security.rate-limit.requests-per-minute=100000",
            "rag.security.daily-call-budget=2"})
    class DailyQuestionBudget {

        @LocalServerPort
        int port;

        @MockitoBean
        RagService ragService;

        @MockitoBean
        EnhancedRagService enhancedRagService;

        /** REV-G1-04: an alternative form of the question endpoint is charged like the canonical one. */
        @Test
        void alternativeFormsOfTheQuestionEndpointAreChargedToTheBudget() throws IOException {
            when(ragService.answer(RagQueryMatchers.anyQuery())).thenReturn(new RagAnswer(RagStatus.NO_EVIDENCE, "none", "basic-v1",
                    List.of(), null, null));
            assertThat(status(request(port, "GET", "/api/rag/v1/%61sk?query=q", "X-API-Key: " + KEY))).isEqualTo(200);
            assertThat(status(request(port, "GET", "/api;x=1/rag/v1/ask?query=q", "X-API-Key: " + KEY)))
                    .isEqualTo(200);
            String over = request(port, "GET", "/api/rag/v1/ask?query=q", "X-API-Key: " + KEY);
            assertThat(status(over)).isEqualTo(429);
            assertThat(over).contains("CALL_BUDGET_EXHAUSTED").contains("Retry-After:");
            assertThat(status(request(port, "GET", "/%61pi/rag/v1/ask?query=q", "X-API-Key: " + KEY))).isEqualTo(429);
            assertThat(status(request(port, "GET", "/api/rag/v1/health"))).as("not a question call").isEqualTo(200);
        }
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    @ActiveProfiles("test")
    @HermeticTestProperties
    @TestPropertySource(properties = {
            "spring.mvc.servlet.path=/svc",
            "rag.security.enabled=true",
            "rag.security.api-keys=" + KEY,
            "rag.security.rate-limit.requests-per-minute=100000",
            "rag.security.daily-call-budget=100000"})
    class WithDispatcherServletPath {

        @LocalServerPort
        int port;

        @MockitoBean
        RagService ragService;

        @MockitoBean
        EnhancedRagService enhancedRagService;

        @Test
        void theProtectedPrefixesFollowTheDispatcherServletPath() throws IOException {
            when(ragService.answer(RagQueryMatchers.anyQuery())).thenReturn(new RagAnswer(RagStatus.NO_EVIDENCE, "none", "basic-v1",
                    List.of(), null, null));
            for (String target : List.of("/svc/api/rag/v1/ask?query=q", "/svc/actuator/prometheus",
                    "/svc/%61pi/rag/v1/ask?query=q", "/svc;x=1/api/rag/v1/ask?query=q")) {
                String response = request(port, "GET", target);
                assertThat(status(response)).as("status of %s", target).isIn(400, 401, 404);
                assertThat(response).as("body of %s", target).doesNotContain("NO_EVIDENCE").doesNotContain("# HELP");
            }
            verifyNoInteractions(ragService, enhancedRagService);
            assertThat(status(request(port, "GET", "/svc/api/rag/v1/ask?query=q", "X-API-Key: " + KEY)))
                    .isEqualTo(200);
            assertThat(status(request(port, "GET", "/svc/actuator/prometheus", "X-API-Key: " + KEY))).isEqualTo(200);
            assertThat(status(request(port, "GET", "/svc/api/rag/v1/health"))).isEqualTo(200);
            assertThat(status(request(port, "GET", "/svc/actuator/health/liveness"))).isEqualTo(200);
        }
    }
}
