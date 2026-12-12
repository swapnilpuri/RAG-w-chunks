package com.rag.learning.demorag.service;

import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.Test;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * AC-FR-MDL-013 end to end: with the production default {@code rag.provider.cloud-enabled=false} (restored here
 * over the hermetic override for doubles), a question through the real controller, strategy and pipeline is
 * refused with 503 PROVIDER_DISABLED, and neither the embedding client, the chat model nor retrieval is touched.
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "rag.provider.cloud-enabled=false")
class CloudProviderDisabledApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    EmbeddingService embeddingService;

    @Autowired
    GoogleGenAiChatModel chatModel;

    @MockitoBean
    ChunkRetrievalService retrieval;

    @Test
    void aQuestionIsRefusedBeforeAnyProviderCall() throws Exception {
        mvc.perform(get("/api/rag/v1/ask").param("query", "What is the refund policy?"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("PROVIDER_DISABLED"));
        mvc.perform(get("/api/rag/v1/ask-enhanced").param("query", "What is the refund policy?"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value("PROVIDER_DISABLED"));
        verifyNoInteractions(embeddingService, chatModel, retrieval);
    }
}
