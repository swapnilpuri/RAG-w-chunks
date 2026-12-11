package com.learning.rag.ingestion;

import com.learning.rag.config.ChunkingProperties;
import com.learning.rag.service.EmbeddingService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/** Wiring of the ingestion pipeline (Batch 2B). */
@Configuration
@EnableConfigurationProperties(ChunkingProperties.class)
public class IngestionConfig {

    /** The pipeline's view of the Gemini embedding client (a method reference, so test mocks keep working). */
    @Bean
    public TextEmbedder textEmbedder(EmbeddingService embeddingService) {
        return embeddingService::generateEmbedding;
    }

    /**
     * The single-instance ingestion lock (REV-B2B-03, ADR-0002). Acquired while the context starts, before
     * startup recovery and before the file route; when another instance owns the database the context fails
     * to start (fail closed). Released when the context closes, after the Camel routes have stopped.
     * Disabled only in hermetic test configurations ({@code rag.ingestion.instance-lock.enabled=false}),
     * where startup recovery is disabled as well.
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "rag.ingestion.instance-lock.enabled", havingValue = "true", matchIfMissing = true)
    public IngestionInstanceLock ingestionInstanceLock(
            @Value("${spring.datasource.url}") String url,
            @Value("${spring.datasource.username:#{null}}") String username,
            @Value("${spring.datasource.password:#{null}}") String password,
            @Value("${rag.ingestion.instance-lock.heartbeat-interval:5s}") Duration heartbeatInterval) {
        IngestionInstanceLock lock = new IngestionInstanceLock(url, username, password, heartbeatInterval);
        lock.acquire();
        return lock;
    }
}
