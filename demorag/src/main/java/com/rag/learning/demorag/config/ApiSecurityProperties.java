package com.rag.learning.demorag.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.List;

/**
 * Interim API protection (M1.4, SEC-001, HD-11a; replaced by OIDC in M3.2), validated at startup.
 *
 * <ul>
 *   <li>{@code rag.security.enabled} (default {@code true}): every {@code /api/**} request and every actuator
 *       endpoint except the health probes needs a valid {@code X-API-Key} header (401 otherwise). Only the
 *       opt-in {@code dev} profile turns it off, and then the HTTP listener must be bound to a loopback address
 *       (HD-11a's "local profile" is this repository's existing {@code dev} profile).</li>
 *   <li>{@code rag.security.api-keys}: the accepted keys, from the environment
 *       ({@code RAG_SECURITY_API_KEYS=key1,key2}); each at least {@value #MIN_KEY_LENGTH} characters. With
 *       security enabled and no key, the service does not start. Keys are compared in constant time and never
 *       logged; a key is identified in logs and metrics only by a short SHA-256 fingerprint.</li>
 *   <li>{@code rag.security.rate-limit.requests-per-minute}: per key (429 RATE_LIMITED beyond it).</li>
 *   <li>{@code rag.security.daily-call-budget}: per key and UTC day, the question endpoints
 *       ({@code /api/rag/v1/ask*}) that can reach a model provider (429 CALL_BUDGET_EXHAUSTED beyond it).</li>
 * </ul>
 */
@Data
@Component
@Validated
@ConfigurationProperties(prefix = "rag.security")
public class ApiSecurityProperties {

    public static final int MIN_KEY_LENGTH = 24;

    private boolean enabled = true;

    @NotNull
    private List<String> apiKeys = new ArrayList<>();

    @NotNull
    private RateLimit rateLimit = new RateLimit();

    @Min(1)
    @Max(10_000_000)
    private int dailyCallBudget = 500;

    @Data
    public static class RateLimit {
        @Min(1)
        @Max(100_000)
        private int requestsPerMinute = 60;
    }
}
