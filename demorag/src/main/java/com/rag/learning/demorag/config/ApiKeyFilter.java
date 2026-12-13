package com.rag.learning.demorag.config;

import com.rag.learning.demorag.api.RagErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * API-key authentication, per-key rate limit and per-key daily call budget (M1.4, SEC-001, HD-11a,
 * AC-M1.4-02). Registered after {@link CorrelationIdFilter}, so every refusal carries the correlation id.
 *
 * <p>Protected: {@code /api/**} and the actuator base path and below ({@code /actuator/**} by default), both
 * under the DispatcherServlet path, except the exact health probes ({@code /actuator/health},
 * {@code /actuator/health/liveness}, {@code /actuator/health/readiness}) and {@code /api/rag/v1/health}, which
 * reveal nothing. CORS preflight requests, by Spring's own definition (OPTIONS with {@code Origin} and
 * {@code Access-Control-Request-Method}), pass, because browsers never send credentials on a preflight and Spring
 * answers a preflight without invoking a handler; the request that follows is checked.
 *
 * <p>Path classification fails closed (REV-G1-01). The container and Spring MVC route on a decoded path without
 * path parameters, while {@link HttpServletRequest#getRequestURI()} is the raw request target, so a raw-prefix
 * check alone could be bypassed ({@code /%61pi/...}, {@code /api;x=1/...}, {@code /actuator;x=1/prometheus}).
 * An exemption is therefore granted only when the raw context path and raw path are already in canonical form:
 * no percent-encoding, path parameter, backslash, control or non-ASCII character, empty segment or dot segment.
 * Such a target means the same thing to the container, to Spring MVC and to this filter. Every other target
 * is authenticated and counted against the question budget, whatever it would be routed to.
 *
 * <p>Keys: the presented {@code X-API-Key} is hashed with SHA-256 and compared with every configured key's
 * hash using {@link MessageDigest#isEqual} (constant time), without an early exit, so neither the match nor
 * its position is observable through timing. Refusals are RFC 7807 problem details with the stable codes
 * UNAUTHORIZED (401, with {@code WWW-Authenticate: ApiKey}), RATE_LIMITED and CALL_BUDGET_EXHAUSTED (429,
 * with {@code Retry-After}). With security disabled (dev profile, loopback only) the limits still apply to
 * one shared anonymous client.
 */
@Slf4j
public class ApiKeyFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-API-Key";
    private static final String ANONYMOUS = "anonymous";

    private final boolean enabled;
    private final List<byte[]> keyHashes;
    private final int requestsPerMinute;
    private final int dailyCallBudget;
    private final Clock clock;
    private final BiConsumer<String, String> rejectionListener;
    private final Map<String, Window> minuteWindows = new ConcurrentHashMap<>();
    private final Map<String, Window> dayWindows = new ConcurrentHashMap<>();
    /** {@code /api} under the DispatcherServlet path. */
    private final String apiRoot;
    /** The actuator base path under the DispatcherServlet path; empty when the actuator is at the root. */
    private final String actuatorRoot;
    private final Set<String> probes;
    private final String questionPrefix;
    private final String retrievePrefix;

    /** With the default DispatcherServlet path ({@code /}) and actuator base path ({@code /actuator}). */
    public ApiKeyFilter(ApiSecurityProperties properties, Clock clock, BiConsumer<String, String> rejectionListener) {
        this(properties, clock, rejectionListener, "/", "/actuator");
    }

    /**
     * @param dispatcherServletPath {@code spring.mvc.servlet.path} ({@code /} by default)
     * @param actuatorBasePath      {@code management.endpoints.web.base-path} ({@code /actuator} by default)
     */
    public ApiKeyFilter(ApiSecurityProperties properties, Clock clock, BiConsumer<String, String> rejectionListener,
                        String dispatcherServletPath, String actuatorBasePath) {
        this.enabled = properties.isEnabled();
        this.keyHashes = properties.getApiKeys().stream().map(String::trim).filter(k -> !k.isEmpty())
                .map(ApiKeyFilter::sha256).toList();
        this.requestsPerMinute = properties.getRateLimit().getRequestsPerMinute();
        this.dailyCallBudget = properties.getDailyCallBudget();
        this.clock = clock;
        this.rejectionListener = rejectionListener;
        String servlet = trimSlashes(dispatcherServletPath);
        this.apiRoot = servlet + "/api";
        this.actuatorRoot = servlet + trimSlashes(actuatorBasePath);
        this.probes = Set.of(actuatorRoot + "/health", actuatorRoot + "/health/liveness",
                actuatorRoot + "/health/readiness", servlet + "/api/rag/v1/health");
        this.questionPrefix = servlet + "/api/rag/v1/ask";
        this.retrievePrefix = servlet + "/api/rag/v1/retrieve";
    }

    /** {@code /} or blank to empty; otherwise a leading slash and no trailing slash. */
    static String trimSlashes(String path) {
        String p = path == null ? "" : path.trim();
        while (p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p.isEmpty() || p.startsWith("/") ? p : "/" + p;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = canonicalPath(request);
        if (path == null) {
            return false;
        }
        if (CorsUtils.isPreFlightRequest(request)) {
            return true;
        }
        boolean protectedPath = path.equals(apiRoot) || path.startsWith(apiRoot + "/")
                || path.equals(actuatorRoot) || path.startsWith(actuatorRoot + "/");
        return !protectedPath || probes.contains(path);
    }

    /**
     * The request target within the context when the raw context path and path are both in canonical form,
     * otherwise null (REV-G1-01). Null is always treated as protected and as a question call.
     */
    static String canonicalPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String context = request.getContextPath() == null ? "" : request.getContextPath();
        if (uri == null || !uri.startsWith(context) || !(context.isEmpty() || isCanonical(context))) {
            return null;
        }
        String path = uri.substring(context.length());
        return isCanonical(path) ? path : null;
    }

    /**
     * A raw path is canonical when it starts with {@code /} and has no percent-encoding, path parameter
     * ({@code ;}), backslash, control, space or non-ASCII character, no empty segment other than a trailing slash
     * and no {@code .} or {@code ..} segment.
     */
    static boolean isCanonical(String path) {
        if (path.isEmpty() || path.charAt(0) != '/') {
            return false;
        }
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == '%' || c == ';' || c == '\\' || c <= 0x20 || c >= 0x7f) {
                return false;
            }
        }
        String[] segments = path.substring(1).split("/", -1);
        for (int i = 0; i < segments.length; i++) {
            String segment = segments[i];
            if (segment.equals(".") || segment.equals("..") || (segment.isEmpty() && i < segments.length - 1)) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String client = ANONYMOUS;
        if (enabled) {
            client = authenticate(request.getHeader(HEADER));
            if (client == null) {
                reject(request, response, RagErrorCode.UNAUTHORIZED, null, "missing-or-invalid-key");
                return;
            }
        }
        Instant now = clock.instant();
        long minute = now.getEpochSecond() / 60;
        if (!minuteWindows.computeIfAbsent(client, c -> new Window()).tryAcquire(minute, requestsPerMinute)) {
            long retryAfter = Math.max(1, (minute + 1) * 60 - now.getEpochSecond());
            reject(request, response, RagErrorCode.RATE_LIMITED, retryAfter, client);
            return;
        }
        if (countsAgainstBudget(request)) {
            LocalDate day = LocalDate.ofInstant(now, ZoneOffset.UTC);
            if (!dayWindows.computeIfAbsent(client, c -> new Window()).tryAcquire(day.toEpochDay(), dailyCallBudget)) {
                long retryAfter = Math.max(1, Duration.between(now,
                        day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant()).getSeconds());
                reject(request, response, RagErrorCode.CALL_BUDGET_EXHAUSTED, retryAfter, client);
                return;
            }
        }
        // ADR-0007: the authenticated subject for authorization, scope and audit (the fingerprint, never the key).
        request.setAttribute(com.rag.learning.demorag.access.Subjects.ATTRIBUTE,
                ANONYMOUS.equals(client) ? com.rag.learning.demorag.access.Subjects.ANONYMOUS
                        : com.rag.learning.demorag.access.Subjects.ofApiKey(client));
        chain.doFilter(request, response);
    }

    /** The key's fingerprint when it matches a configured key, otherwise null. Constant time over all keys. */
    String authenticate(String presented) {
        if (presented == null || presented.isEmpty()) {
            return null;
        }
        byte[] hash = sha256(presented);
        boolean match = false;
        for (byte[] candidate : keyHashes) {
            match |= MessageDigest.isEqual(hash, candidate);
        }
        return match ? fingerprint(hash) : null;
    }

    /**
     * The question endpoints and the retrieval-only endpoint (M3.1: it embeds the query), which can reach a
     * model provider. A non-canonical target counts too (fail closed, REV-G1-01/REV-G1-04):
     * {@code /api/rag/v1/%61sk} is routed to the question endpoint by Spring MVC.
     */
    private boolean countsAgainstBudget(HttpServletRequest request) {
        String path = canonicalPath(request);
        return path == null || path.startsWith(questionPrefix) || path.startsWith(retrievePrefix);
    }

    private void reject(HttpServletRequest request, HttpServletResponse response, RagErrorCode code, Long retryAfter,
                        String client) throws IOException {
        String correlationId = CorrelationIdFilter.of(request);
        log.info("Rejected {} {}: {} (client {})", request.getMethod(), request.getRequestURI(), code, client);
        rejectionListener.accept(code.name(), client);
        response.setStatus(code.status().value());
        if (code == RagErrorCode.UNAUTHORIZED) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "ApiKey header=\"" + HEADER + "\"");
        }
        if (retryAfter != null) {
            response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(retryAfter));
        }
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        // Same problem-detail shape as RagExceptionHandler (errorCode, detail, legacy error/message). Every value
        // is a fixed string or a safe token (the correlation id is [A-Za-z0-9._-] or a UUID), so no escaping.
        String detail = switch (code) {
            case UNAUTHORIZED -> "Send a valid API key in the " + HEADER + " header.";
            case RATE_LIMITED -> "The request rate limit of this API key was exceeded.";
            default -> "The daily call budget of this API key is exhausted until 00:00 UTC.";
        };
        String body = "{\"type\":\"" + code.type() + "\",\"title\":\"" + code.title() + "\",\"status\":"
                + code.status().value() + ",\"detail\":\"" + detail + "\",\"errorCode\":\"" + code.name() + "\""
                + ",\"correlationId\":" + (correlationId == null ? "null" : "\"" + correlationId + "\"")
                + ",\"error\":\"Failed to process query\",\"message\":\"" + detail + "\"}";
        response.getWriter().write(body);
    }

    static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** First 8 hex digits of the key's SHA-256: enough to tell keys apart in logs, useless for guessing. */
    private static String fingerprint(byte[] hash) {
        return "key-" + HexFormat.of().formatHex(hash, 0, 4);
    }

    /**
     * A fixed window counter: at most {@code limit} acquisitions per window id. The window only moves forward: a
     * clock that steps back (for example across 00:00 UTC) keeps counting in the latest window instead of
     * opening a fresh one (REV-G1-04).
     */
    static final class Window {
        private long id = Long.MIN_VALUE;
        private int count;

        synchronized boolean tryAcquire(long windowId, int limit) {
            if (windowId > id) {
                id = windowId;
                count = 0;
            }
            if (count >= limit) {
                return false;
            }
            count++;
            return true;
        }
    }
}
