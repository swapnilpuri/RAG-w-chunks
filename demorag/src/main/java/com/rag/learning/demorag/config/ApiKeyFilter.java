package com.rag.learning.demorag.config;

import com.rag.learning.demorag.api.RagErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * API-key authentication, per-key rate limit and per-key daily call budget (M1.4, SEC-001, HD-11a,
 * AC-M1.4-02). Registered after {@link CorrelationIdFilter}, so every refusal carries the correlation id.
 *
 * <p>Protected: {@code /api/**} and {@code /actuator/**}, except the health probes ({@code /actuator/health}
 * and below) and {@code /api/rag/v1/health}, which reveal nothing. CORS preflight requests (OPTIONS with
 * {@code Access-Control-Request-Method}) pass, because browsers never send credentials on a preflight; the
 * request that follows is checked.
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

    public ApiKeyFilter(ApiSecurityProperties properties, Clock clock, BiConsumer<String, String> rejectionListener) {
        this.enabled = properties.isEnabled();
        this.keyHashes = properties.getApiKeys().stream().map(String::trim).filter(k -> !k.isEmpty())
                .map(ApiKeyFilter::sha256).toList();
        this.requestsPerMinute = properties.getRateLimit().getRequestsPerMinute();
        this.dailyCallBudget = properties.getDailyCallBudget();
        this.clock = clock;
        this.rejectionListener = rejectionListener;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        boolean protectedPath = path.startsWith("/api/") || path.equals("/actuator") || path.startsWith("/actuator/");
        boolean probe = path.equals("/actuator/health") || path.startsWith("/actuator/health/")
                || path.equals("/api/rag/v1/health");
        boolean preflight = "OPTIONS".equals(request.getMethod())
                && request.getHeader(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD) != null;
        return !protectedPath || probe || preflight;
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

    /** The question endpoints, which can reach a model provider. */
    private static boolean countsAgainstBudget(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return path.startsWith("/api/rag/v1/ask");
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

    /** A fixed window counter: at most {@code limit} acquisitions per window id. */
    private static final class Window {
        private long id = Long.MIN_VALUE;
        private int count;

        synchronized boolean tryAcquire(long windowId, int limit) {
            if (windowId != id) {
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
