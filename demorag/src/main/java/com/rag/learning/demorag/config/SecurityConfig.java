package com.rag.learning.demorag.config;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;

/**
 * Wiring of the interim API protection (M1.4, SEC-001, HD-11a). Startup refuses an insecure configuration:
 * <ul>
 *   <li>security enabled without an API key, or with a key shorter than
 *       {@value ApiSecurityProperties#MIN_KEY_LENGTH} characters;</li>
 *   <li>security disabled while the HTTP listener is not bound to a loopback address (checked when the web
 *       server has started, so it applies to the real listener);</li>
 *   <li>a separate management server port, whose actuator endpoints the filter would not cover (REV-G1-01).</li>
 * </ul>
 */
@Configuration
@Slf4j
public class SecurityConfig {

    @Bean
    public FilterRegistrationBean<ApiKeyFilter> apiKeyFilter(ApiSecurityProperties properties,
                                                             ObjectProvider<MeterRegistry> meterRegistry,
                                                             Environment environment) {
        validate(properties);
        requireSharedManagementServer(environment.getProperty("management.server.port"),
                environment.getProperty("server.port"));
        if (properties.isEnabled()) {
            log.info("API key protection enabled: {} key(s), {} requests/minute and {} question calls/day per key",
                    properties.getApiKeys().size(), properties.getRateLimit().getRequestsPerMinute(),
                    properties.getDailyCallBudget());
        } else {
            log.warn("API key protection DISABLED (rag.security.enabled=false); allowed only on a loopback listener");
        }
        MeterRegistry registry = meterRegistry.getIfAvailable();
        ApiKeyFilter filter = new ApiKeyFilter(properties, Clock.systemUTC(), (code, client) -> {
            if (registry != null) {
                Counter.builder("rag.security.rejections").description("API requests refused by the API-key filter")
                        .tag("code", code).register(registry).increment();
            }
        }, environment.getProperty("spring.mvc.servlet.path", "/"),
                environment.getProperty("management.endpoints.web.base-path", "/actuator"));
        FilterRegistrationBean<ApiKeyFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        registration.addUrlPatterns("/*");
        return registration;
    }

    static void validate(ApiSecurityProperties properties) {
        if (!properties.isEnabled()) {
            return;
        }
        long keys = properties.getApiKeys().stream().map(String::trim).filter(k -> !k.isEmpty()).count();
        if (keys == 0) {
            throw new IllegalStateException("rag.security.enabled=true but no API key is configured. Set "
                    + "RAG_SECURITY_API_KEYS (comma-separated, each at least " + ApiSecurityProperties.MIN_KEY_LENGTH
                    + " characters), or use the loopback-only dev profile.");
        }
        if (properties.getApiKeys().stream().map(String::trim).filter(k -> !k.isEmpty())
                .anyMatch(k -> k.length() < ApiSecurityProperties.MIN_KEY_LENGTH)) {
            throw new IllegalStateException("Every rag.security.api-keys entry must have at least "
                    + ApiSecurityProperties.MIN_KEY_LENGTH + " characters.");
        }
    }

    /**
     * The actuator must be served by the main web server (REV-G1-01). A separate management port runs the
     * actuator in a child context whose server does not carry this filter, so its endpoints would be unprotected.
     * Allowed: unset, the same port as {@code server.port}, or {@code -1} (actuator not served over HTTP).
     */
    static void requireSharedManagementServer(String managementPort, String serverPort) {
        if (managementPort == null || managementPort.isBlank()) {
            return;
        }
        String management = managementPort.trim();
        String server = serverPort == null || serverPort.isBlank() ? "8080" : serverPort.trim();
        if (management.equals("-1") || (management.equals(server) && !management.equals("0"))) {
            return;
        }
        throw new IllegalStateException("management.server.port=" + management + " would serve the actuator on a "
                + "separate server without the API-key filter. Leave it unset, set it to server.port, or set -1.");
    }

    /** With security disabled, the started HTTP listener must be bound to a loopback address. */
    @Bean
    public ApplicationListener<WebServerInitializedEvent> openApiLoopbackGuard(ApiSecurityProperties properties,
                                                                               Environment environment) {
        return event -> {
            if (!properties.isEnabled()) {
                requireLoopback(environment.getProperty("server.address"));
            }
        };
    }

    static void requireLoopback(String serverAddress) {
        if (serverAddress == null || serverAddress.isBlank()) {
            throw new IllegalStateException("rag.security.enabled=false but server.address is not set, so the HTTP "
                    + "listener binds all interfaces. Set server.address=127.0.0.1 or enable API key protection.");
        }
        try {
            if (!InetAddress.getByName(serverAddress.trim()).isLoopbackAddress()) {
                throw new IllegalStateException("rag.security.enabled=false but server.address '" + serverAddress
                        + "' is not a loopback address.");
            }
        } catch (UnknownHostException e) {
            throw new IllegalStateException("rag.security.enabled=false but server.address '" + serverAddress
                    + "' cannot be resolved to a loopback address.", e);
        }
    }
}
