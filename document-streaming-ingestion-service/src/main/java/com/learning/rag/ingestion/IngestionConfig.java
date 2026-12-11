package com.learning.rag.ingestion;

import com.learning.rag.config.ChunkingProperties;
import com.learning.rag.service.EmbeddingService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wiring of the ingestion pipeline (Batch 2B). */
@Configuration
@EnableConfigurationProperties(ChunkingProperties.class)
public class IngestionConfig {

    /** The pipeline's view of the Gemini embedding client (a method reference, so test mocks keep working). */
    @Bean
    public TextEmbedder textEmbedder(EmbeddingService embeddingService) {
        return embeddingService::generateEmbedding;
    }
}
