package com.rag.learning.demorag.it;

import org.mockito.Mockito;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Provider-facing mocks for the startup-refusal checks of {@link DemoragDatabaseIT}, which start the
 * application outside the Spring test framework. A top-level {@link TestConfiguration}: it is never
 * picked up by component scanning or used as a test class's nested configuration, and no real provider
 * client is created.
 */
@TestConfiguration(proxyBeanMethods = false)
class RefusalStartupMocks {

    @Bean(name = "googleGenAiChatModel")
    GoogleGenAiChatModel googleGenAiChatModel() {
        return Mockito.mock(GoogleGenAiChatModel.class);
    }

    @Bean
    EmbeddingModel embeddingModel() {
        return Mockito.mock(EmbeddingModel.class);
    }

    @Bean
    VectorStore vectorStore() {
        return Mockito.mock(VectorStore.class);
    }
}
