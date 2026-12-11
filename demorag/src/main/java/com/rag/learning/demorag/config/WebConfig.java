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
 */
@Configuration
public class WebConfig {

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
            }
        };
    }
}
