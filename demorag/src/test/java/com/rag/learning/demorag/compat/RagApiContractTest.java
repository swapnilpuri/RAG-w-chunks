package com.rag.learning.demorag.compat;

import com.rag.learning.demorag.support.RagQueryMatchers;
import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.api.RagStatus;
import com.rag.learning.demorag.service.ChunkResult;
import com.rag.learning.demorag.service.ContextBuilder;
import com.rag.learning.demorag.service.EnhancedRagService;
import com.rag.learning.demorag.service.RagAnswer;
import com.rag.learning.demorag.service.RagPipeline;
import com.rag.learning.demorag.service.RagService;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The /api/rag/v1 contract (HD-06; Batch 2B: DEF-019, AC-M1.3-06). Routes and the original fields
 * ({@code query}, {@code response}, {@code processingTimeMs}, {@code service}, ask-enhanced {@code features})
 * keep their names and types; {@code status}, {@code strategyId}, {@code correlationId} and {@code sources}
 * are additive (docs/api/rag-v1.openapi.yaml).
 *
 * <p>SEC-004a (CP-2A-03) pinned the pre-HD-06 behaviour here; Batch 2B supersedes these assertions, as HD-06
 * requires (recorded in docs/milestones/M1.2/SUPERSEDED_TEST_ASSERTIONS.md): exactly four keys (now four
 * plus the additive ones), the GET default query "What is RAG?" (now 400), the empty-query body
 * {@code {"error":"Query cannot be empty"}} (now a problem detail that keeps {@code error} and has
 * {@code message} "Query cannot be empty"), and the 500 body carrying the exception message (now a
 * classified problem detail without it). The RAG services are mocks: no retrieval, embedding or model call.
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
class RagApiContractTest {

    static final List<String> ORIGINAL_FIELDS = List.of("query", "response", "processingTimeMs", "service");
    /** M3.1 adds {@code traceId} (ADR-0006; SA-M3-12) and {@code strategy}/{@code strategyConfigId} (ADR-0005; SA-M3-16). */
    static final List<String> ADDITIVE_FIELDS = List.of("status", "strategyId", "correlationId", "sources", "traceId",
            "strategy", "strategyConfigId");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper jsonMapper;

    @MockitoBean
    private RagService ragService;

    @MockitoBean
    private EnhancedRagService enhancedRagService;

    static RagAnswer answered(String text, String strategy) {
        ChunkResult chunk = new ChunkResult();
        chunk.setDocumentId("doc-1");
        chunk.setFilename("policy.md");
        chunk.setFileType("md");
        chunk.setChunkIndex(3);
        chunk.setDistance(0.25);
        return new RagAnswer(RagStatus.ANSWERED, text, strategy,
                List.of(new ContextBuilder.Item(1, ContextBuilder.Kind.MATCH, 1, chunk)), null, null);
    }

    @Test
    void getAskReturnsTheOriginalFieldsPlusTheAdditiveOnes() throws Exception {
        when(ragService.answer(RagQueryMatchers.query("hello"))).thenReturn(answered("basic answer", RagPipeline.Strategy.BASIC.id()));
        MvcResult result = mvc.perform(get("/api/rag/v1/ask").param("query", "hello").header("X-Correlation-Id", "corr-1"))
                .andExpect(status().isOk()).andExpect(header().string("X-Correlation-Id", "corr-1")).andReturn();
        Map<String, Object> body = json(result);
        assertThat(body).containsOnlyKeys(concat(ORIGINAL_FIELDS, ADDITIVE_FIELDS));
        assertThat(body.get("traceId")).as("the trace id of the response header")
                .isEqualTo(result.getResponse().getHeader("X-Trace-Id")).asString().matches("[0-9a-f]{32}");
        assertThat(body).containsEntry("query", "hello").containsEntry("response", "basic answer")
                .containsEntry("service", "basic").containsEntry("status", "ANSWERED")
                .containsEntry("strategyId", "basic-v1").containsEntry("correlationId", "corr-1");
        assertThat(body.get("processingTimeMs")).isInstanceOfAny(Integer.class, Long.class);
        assertThat(body.get("sources")).isEqualTo(List.of(Map.of("position", 1, "kind", "MATCH", "rank", 1,
                "documentId", "doc-1", "filename", "policy.md", "fileType", "md", "chunkIndex", 3, "similarity", 0.75,
                "spanStatus", "UNAVAILABLE"))); // SA-M3-18: the additive citation status (no chunk id or offsets here)
    }

    @Test
    void getAskWithoutAQueryIsA400AndCallsNothing() throws Exception {
        Map<String, Object> body = json(mvc.perform(get("/api/rag/v1/ask")).andExpect(status().isBadRequest()).andReturn());
        assertThat(body).containsEntry("errorCode", "INVALID_REQUEST").containsEntry("status", 400);
        verifyNoInteractions(ragService, enhancedRagService);
    }

    @Test
    void getAskEnhancedKeepsTheFeaturesObject() throws Exception {
        when(enhancedRagService.answer(RagQueryMatchers.query("hello"))).thenReturn(answered("enhanced answer", RagPipeline.Strategy.ENHANCED.id()));
        Map<String, Object> body = json(mvc.perform(get("/api/rag/v1/ask-enhanced").param("query", "hello"))
                .andExpect(status().isOk()).andReturn());
        assertThat(body).containsOnlyKeys(concat(ORIGINAL_FIELDS, ADDITIVE_FIELDS, List.of("features")));
        assertThat(body).containsEntry("service", "enhanced").containsEntry("response", "enhanced answer")
                .containsEntry("strategyId", "enhanced-v1");
        assertThat(body.get("features")).isEqualTo(Map.of(
                "adjacentChunks", true, "contextOptimization", true, "deduplication", true));
    }

    @Test
    void postAskWithOnlyAQueryIsTheBasicServiceAsUsedByTheAngularClient() throws Exception {
        when(ragService.answer(RagQueryMatchers.query("from the ui"))).thenReturn(answered("basic answer", "basic-v1"));
        Map<String, Object> body = json(mvc.perform(post("/api/rag/v1/ask")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"query\":\"from the ui\"}"))
                .andExpect(status().isOk()).andReturn());
        assertThat(body).containsOnlyKeys(concat(ORIGINAL_FIELDS, ADDITIVE_FIELDS));
        assertThat(body).containsEntry("service", "basic").containsEntry("response", "basic answer");
        verifyNoInteractions(enhancedRagService);
    }

    @Test
    void postAskAcceptsEnhancedAsAStringAndAsAJsonBoolean() throws Exception {
        when(enhancedRagService.answer(RagQueryMatchers.query("q"))).thenReturn(answered("enhanced answer", "enhanced-v1"));
        for (String enhanced : new String[] {"\"true\"", "true"}) {
            Map<String, Object> body = json(mvc.perform(post("/api/rag/v1/ask")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"query\":\"q\",\"enhanced\":" + enhanced + "}"))
                    .andExpect(status().isOk()).andReturn());
            assertThat(body).as("enhanced=%s", enhanced)
                    .containsEntry("service", "enhanced").containsEntry("response", "enhanced answer");
        }
    }

    @Test
    void noEvidenceIsA200AbstentionNotAnError() throws Exception {
        when(ragService.answer(RagQueryMatchers.query("q"))).thenReturn(new RagAnswer(RagStatus.NO_EVIDENCE, RagPipeline.NO_EVIDENCE_RESPONSE,
                "basic-v1", List.of(), null, null));
        Map<String, Object> body = json(mvc.perform(get("/api/rag/v1/ask").param("query", "q"))
                .andExpect(status().isOk()).andReturn());
        assertThat(body).containsEntry("status", "NO_EVIDENCE").containsEntry("response", RagPipeline.NO_EVIDENCE_RESPONSE)
                .containsEntry("sources", List.of()).doesNotContainKey("errorCode");
    }

    @Test
    void anEmptyQueryIsAProblemDetailThatKeepsTheLegacyFields() throws Exception {
        Map<String, Object> body = json(mvc.perform(post("/api/rag/v1/ask")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"query\":\"\"}"))
                .andExpect(status().isBadRequest()).andReturn());
        assertThat(body).containsEntry("errorCode", "INVALID_REQUEST").containsEntry("message", "Query cannot be empty")
                .containsEntry("detail", "Query cannot be empty").containsKeys("error", "type", "title", "correlationId");
        verifyNoInteractions(ragService, enhancedRagService);
    }

    @Test
    void aTooLongQueryIsRejectedBeforeAnyDownstreamCall() throws Exception {
        mvc.perform(get("/api/rag/v1/ask").param("query", "x".repeat(4001))).andExpect(status().isBadRequest());
        verifyNoInteractions(ragService, enhancedRagService);
    }

    @Test
    void anUnexpectedFailureIsAnInternalErrorWithoutTheExceptionMessage() throws Exception {
        when(ragService.answer(RagQueryMatchers.query("q"))).thenThrow(new IllegalStateException("boom at jdbc:postgresql://secret-host"));
        MvcResult result = mvc.perform(get("/api/rag/v1/ask").param("query", "q"))
                .andExpect(status().isInternalServerError()).andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain("boom", "secret-host", "IllegalStateException");
        assertThat(json(result)).containsEntry("errorCode", "INTERNAL_ERROR").containsEntry("status", 500);
    }

    @Test
    void malformedJsonIsAnInvalidRequest() throws Exception {
        Map<String, Object> body = json(mvc.perform(post("/api/rag/v1/ask").contentType(MediaType.APPLICATION_JSON)
                .content("{\"query\":")).andExpect(status().isBadRequest()).andReturn());
        assertThat(body).containsEntry("errorCode", "INVALID_REQUEST");
        verifyNoInteractions(ragService, enhancedRagService);
    }

    @Test
    void everyErrorCodeMapsToItsDocumentedStatusAsAProblemDetail() throws Exception {
        // M1.4 adds five codes (SA-M1.4-02, docs/milestones/M1.4/SUPERSEDED_TEST_ASSERTIONS.md); the eight
        // accepted mappings are unchanged and the size check below still forces every new code to be listed.
        Map<RagErrorCode, Integer> documented = Map.ofEntries(
                Map.entry(RagErrorCode.INVALID_REQUEST, 400), Map.entry(RagErrorCode.INVALID_CONFIGURATION, 500),
                Map.entry(RagErrorCode.EMBEDDING_FAILURE, 502), Map.entry(RagErrorCode.RETRIEVAL_FAILURE, 503),
                Map.entry(RagErrorCode.DATABASE_UNAVAILABLE, 503), Map.entry(RagErrorCode.PROVIDER_TIMEOUT, 504),
                Map.entry(RagErrorCode.PROVIDER_UNAVAILABLE, 503), Map.entry(RagErrorCode.INTERNAL_ERROR, 500),
                Map.entry(RagErrorCode.UNAUTHORIZED, 401), Map.entry(RagErrorCode.RATE_LIMITED, 429),
                Map.entry(RagErrorCode.CALL_BUDGET_EXHAUSTED, 429), Map.entry(RagErrorCode.PROVIDER_DISABLED, 503),
                Map.entry(RagErrorCode.PROVIDER_BUDGET_EXHAUSTED, 503),
                // M3 adds two codes (SA-M3-11, docs/milestones/M3/SUPERSEDED_TEST_ASSERTIONS.md).
                Map.entry(RagErrorCode.NOT_FOUND, 404), Map.entry(RagErrorCode.FORBIDDEN, 403),
                Map.entry(RagErrorCode.BUDGET_EXCEEDED, 429));
        assertThat(documented).hasSize(RagErrorCode.values().length);
        for (RagErrorCode code : RagErrorCode.values()) {
            doThrow(new RagPipelineException(code, "Safe detail for " + code + ".",
                    new RuntimeException("provider said: api key AIza-not-a-key rejected"))).when(ragService).answer(RagQueryMatchers.query("q"));
            MvcResult result = mvc.perform(get("/api/rag/v1/ask").param("query", "q")).andReturn();
            assertThat(result.getResponse().getStatus()).as(code.name()).isEqualTo(documented.get(code));
            assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            assertThat(result.getResponse().getContentAsString()).doesNotContain("AIza", "provider said");
            Map<String, Object> body = jsonMapper.readValue(result.getResponse().getContentAsString(), Map.class);
            assertThat(body).containsEntry("errorCode", code.name()).containsEntry("status", documented.get(code))
                    .containsEntry("type", code.type()).containsEntry("title", code.title())
                    .containsEntry("detail", "Safe detail for " + code + ".").containsKey("correlationId");
        }
    }

    @Test
    void healthKeepsItsFieldsAndTypes() throws Exception {
        Map<String, Object> body = json(mvc.perform(get("/api/rag/v1/health"))
                .andExpect(status().isOk()).andReturn());
        assertThat(body).isEqualTo(Map.of(
                "status", "UP", "service", "RAG", "chunkedMode", true, "enhancedAvailable", true));
    }

    @Test
    void corsStillAllowsOnlyTheAngularDevServerToPostAsk() throws Exception {
        mvc.perform(options("/api/rag/v1/ask")
                        .header("Origin", "http://localhost:4200")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
        mvc.perform(options("/api/rag/v1/ask")
                        .header("Origin", "http://evil.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }

    @SafeVarargs
    static String[] concat(List<String>... lists) {
        return java.util.Arrays.stream(lists).flatMap(List::stream).toArray(String[]::new);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> json(MvcResult result) throws Exception {
        assertThat(result.getResponse().getContentType()).satisfiesAnyOf(
                t -> assertThat(t).startsWith(MediaType.APPLICATION_JSON_VALUE),
                t -> assertThat(t).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE));
        return jsonMapper.readValue(result.getResponse().getContentAsString(), Map.class);
    }

    @Test
    void anExceededUsageBudgetIs429WithRetryAfterUntilMidnightUtc() throws Exception {
        // FR-MDL-014 (ADR-0009): refused before the provider call, retry at the next UTC day.
        doThrow(new RagPipelineException(RagErrorCode.BUDGET_EXCEEDED, "The usage budget is exhausted until 00:00 UTC."))
                .when(ragService).answer(RagQueryMatchers.query("q"));
        MvcResult result = mvc.perform(get("/api/rag/v1/ask").param("query", "q")).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(429);
        long retryAfter = Long.parseLong(result.getResponse().getHeader("Retry-After"));
        assertThat(retryAfter).isBetween(1L, 86_400L);
        assertThat(json(result)).containsEntry("errorCode", "BUDGET_EXCEEDED");
    }
}
