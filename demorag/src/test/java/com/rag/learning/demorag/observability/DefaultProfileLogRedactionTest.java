package com.rag.learning.demorag.observability;

import com.rag.learning.demorag.service.ChunkResult;
import com.rag.learning.demorag.service.ChunkRetrievalService;
import com.rag.learning.demorag.service.EmbeddingService;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import reactor.core.publisher.Flux;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * AC-FR-OBS-012 (SEC-003): with the default logging configuration, a question answered through the real
 * controller, strategy and pipeline, an abstention and a failed provider call leave no raw query, evidence
 * text or answer in the log output, also when the provider's error message echoes the query. A positive
 * control shows that the request was logged (counts, status, codes).
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class DefaultProfileLogRedactionTest {

    static final String QUERY = "QUERY-MARKER-7f3a what is the refund window for disputed card payments";
    static final String EVIDENCE = "EVIDENCE-MARKER-91c2 refunds are accepted within 30 days";
    static final String ANSWER = "ANSWER-MARKER-5d0e within 30 days";

    @Autowired
    MockMvc mvc;

    @Autowired
    EmbeddingService embeddingService;

    @Autowired
    GoogleGenAiChatModel chatModel;

    @MockitoBean
    ChunkRetrievalService retrieval;

    /** Hermetic context (no database): the M3.2 scope lookup returns the default knowledge base. */
    @MockitoBean
    com.rag.learning.demorag.access.AccessScopeResolver scopes;

    /** SA-M3-14: the durable budget needs the database; here it admits every call (returns no reservation). */
    @MockitoBean
    com.rag.learning.demorag.usage.BudgetGuard usageBudget;

    static float[] unit() {
        float[] v = new float[3072];
        v[0] = 1f;
        return v;
    }

    static ChunkResult chunk() {
        ChunkResult c = new ChunkResult();
        c.setId("doc-1-0");
        c.setDocumentId("doc-1");
        c.setFilename("payments.md");
        c.setFileType("md");
        c.setChunkIndex(0);
        c.setContent(EVIDENCE);
        c.setDistance(0.1);
        return c;
    }

    @Test
    void neitherQueryEvidenceNorAnswerIsLogged(CapturedOutput output) throws Exception {
        when(embeddingService.generateEmbedding(anyString())).thenReturn(unit());
        when(scopes.resolve(any(), any())).thenReturn(com.rag.learning.demorag.service.RetrievalScope.legacyDefault());
        List<ChunkResult> matched = List.of(chunk());
        doReturn(new ChunkRetrievalService.Evidence(new ChunkRetrievalService.RetrievalOutcome(matched,
                ChunkRetrievalService.SearchPath.ANN_EXACT_RERANK, null), matched, List.of()))
                .when(retrieval).retrieveEvidence(any(float[].class), anyInt(), anyDouble(), anyInt(), any(com.rag.learning.demorag.service.RetrievalScope.class));
        when(chatModel.stream(any(Prompt.class)))
                .thenReturn(Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage(ANSWER))))));

        mvc.perform(get("/api/rag/v1/ask").param("query", QUERY)).andExpect(status().isOk());
        mvc.perform(post("/api/rag/v1/ask").contentType("application/json")
                .content("{\"query\":\"" + QUERY + "\",\"enhanced\":true}")).andExpect(status().isOk());

        // Abstention path.
        doReturn(new ChunkRetrievalService.Evidence(new ChunkRetrievalService.RetrievalOutcome(List.of(),
                ChunkRetrievalService.SearchPath.ANN_EXACT_RERANK, null), List.of(), List.of()))
                .when(retrieval).retrieveEvidence(any(float[].class), anyInt(), anyDouble(), anyInt(), any(com.rag.learning.demorag.service.RetrievalScope.class));
        mvc.perform(get("/api/rag/v1/ask").param("query", QUERY)).andExpect(status().isOk());

        // Provider failure whose message echoes the query and the evidence (as some provider errors do).
        reset(chatModel);
        doReturn(new ChunkRetrievalService.Evidence(new ChunkRetrievalService.RetrievalOutcome(matched,
                ChunkRetrievalService.SearchPath.ANN_EXACT_RERANK, null), matched, List.of()))
                .when(retrieval).retrieveEvidence(any(float[].class), anyInt(), anyDouble(), anyInt(), any(com.rag.learning.demorag.service.RetrievalScope.class));
        when(chatModel.stream(any(Prompt.class))).thenThrow(
                new IllegalStateException("provider rejected prompt: " + QUERY + " / " + EVIDENCE));
        mvc.perform(get("/api/rag/v1/ask").param("query", QUERY)).andExpect(status().is5xxServerError());

        String logs = output.getAll();
        assertThat(logs).as("positive control: the requests were logged")
                .contains("Query answered by", "status=ANSWERED", "status=NO_EVIDENCE", "PROVIDER_UNAVAILABLE");
        assertThat(logs).doesNotContain("QUERY-MARKER-7f3a", "EVIDENCE-MARKER-91c2", "ANSWER-MARKER-5d0e",
                "refund window", "within 30 days");
    }
}
