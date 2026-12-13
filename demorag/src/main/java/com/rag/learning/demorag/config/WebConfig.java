package com.rag.learning.demorag.config;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * CORS for the RAG API (M1.4, SEC-010): the allowed origins come from configuration per profile
 * ({@link CorsProperties}) instead of being hard-coded; exact origins only, never a wildcard. The mapping itself
 * (POST {@code /api/rag/v1/ask}, any request header, credentials allowed) is unchanged.
 *
 * <p>The Studio shell (ADR-0010) also calls the other {@code /api/rag/v1/**} endpoints from the same origins. That
 * second mapping is narrower: the methods the API uses, only the request headers the shell sends (ADR-0010 §3),
 * the response headers it reads, and no credentials (the shell authenticates with a header, never a cookie). It is
 * registered after the first, so {@code /ask} keeps its accepted contract (the first matching mapping applies).
 */
@Configuration
public class WebConfig {

    /** Methods of the Studio mapping. */
    public static final List<String> STUDIO_METHODS = List.of("GET", "POST", "PUT", "DELETE");
    /** Request headers the Studio shell sends (ADR-0010 §3). */
    public static final List<String> STUDIO_REQUEST_HEADERS =
            List.of("Content-Type", "Accept", "X-API-Key", "X-Correlation-Id", "traceparent");
    /** Response headers the Studio shell reads. */
    public static final List<String> STUDIO_EXPOSED_HEADERS = List.of("X-Trace-Id", "X-Correlation-Id", "Retry-After");

    @Bean
    public WebMvcConfigurer corsConfigurer(CorsProperties cors) {
        return new WebMvcConfigurer() {
            @Override
            public void addCorsMappings(CorsRegistry registry) {
                List<String> origins = cors.getAllowedOrigins().stream().map(String::trim).filter(o -> !o.isEmpty()).toList();
                if (origins.isEmpty()) {
                    return;
                }
                if (origins.contains("*")) {
                    throw new IllegalStateException("rag.cors.allowed-origins must list exact origins, not '*'");
                }
                // Mapping, methods, headers and credentials unchanged from the accepted contract
                // (RagApiContractTest); only the origins are now configuration.
                registry.addMapping("/api/rag/v1/ask")
                        .allowedOrigins(origins.toArray(String[]::new))
                        .allowedMethods("POST")
                        .allowedHeaders("*")
                        .allowCredentials(true);
                registry.addMapping("/api/rag/v1/**")
                        .allowedOrigins(origins.toArray(String[]::new))
                        .allowedMethods(STUDIO_METHODS.toArray(String[]::new))
                        .allowedHeaders(STUDIO_REQUEST_HEADERS.toArray(String[]::new))
                        .exposedHeaders(STUDIO_EXPOSED_HEADERS.toArray(String[]::new))
                        .allowCredentials(false);
            }
        };
    }
}
