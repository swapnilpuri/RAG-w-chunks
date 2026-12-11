package com.rag.learning.demorag.config;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.List;

/**
 * Browser origins allowed to call {@code /api/rag/v1/**} (M1.4, SEC-010), configured per profile:
 * {@code rag.cors.allowed-origins} (environment {@code RAG_CORS_ALLOWED_ORIGINS}). Exact origins only, no
 * wildcard; an empty list disables cross-origin access.
 */
@Data
@Component
@Validated
@ConfigurationProperties(prefix = "rag.cors")
public class CorsProperties {

    @NotNull
    private List<String> allowedOrigins = new ArrayList<>();
}
