package com.rag.learning.demorag.m0;

import com.rag.learning.demorag.service.ChunkResult;
import com.rag.learning.demorag.service.ChunkRetrievalService;
import com.rag.learning.demorag.service.EmbeddingService;
import com.rag.learning.demorag.service.EnhancedRagService;
import com.rag.learning.demorag.service.RagService;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/**
 * M0 scratch-only runtime harness (NOT part of the repository).
 * Exercises RagService / EnhancedRagService / ChunkRetrievalService /
 * RagController against a DISPOSABLE pgvector DB with synthetic random
 * vectors. Both the Gemini chat model and the embedding service are mocked;
 * no provider call can occur.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:postgresql://127.0.0.1:55432/rag_db",
    "spring.datasource.username=rag_user",
    "spring.datasource.password=m0_disposable",
    "spring.ai.google.genai.api-key=m0-placeholder-never-used",
    "spring.ai.google.genai.embedding.api-key=m0-placeholder-never-used",
    "embedding.gemini.api-key=m0-placeholder-never-used",
    "logging.level.org.springframework.jdbc.core=INFO"
})
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class M0RetrievalHarnessIT {

    @MockitoBean GoogleGenAiChatModel chatModel;
    @MockitoBean EmbeddingService embeddingService;
    @MockitoSpyBean ChunkRetrievalService retrieval;

    @Autowired RagService ragService;
    @Autowired EnhancedRagService enhancedRagService;
    @Autowired JdbcTemplate jdbc;
    @Autowired TestRestTemplate http;

    static final List<String> PROMPTS = new ArrayList<>();
    static JdbcTemplate staticJdbc;

    static float[] unit(long seed) {
        java.util.Random r = new java.util.Random(seed);
        float[] v = new float[3072]; double n = 0;
        for (int i = 0; i < v.length; i++) { v[i] = (float) r.nextGaussian(); n += v[i] * v[i]; }
        n = Math.sqrt(n);
        for (int i = 0; i < v.length; i++) v[i] /= (float) n;
        return v;
    }

    static float[] mix(float[]... parts) {
        float[] v = new float[3072]; double n = 0;
        for (float[] p : parts) for (int i = 0; i < v.length; i++) v[i] += p[i];
        for (float x : v) n += x * x; n = Math.sqrt(n);
        for (int i = 0; i < v.length; i++) v[i] /= (float) n;
        return v;
    }

    static String lit(float[] v) {
        return IntStream.range(0, v.length).mapToObj(i -> Float.toString(v[i])).collect(Collectors.joining(",", "[", "]"));
    }

    static long seed(String doc, int idx) { return (doc + "#" + idx).hashCode(); }

    @BeforeEach
    void setUp() {
        staticJdbc = jdbc;
        PROMPTS.clear();
        reset(chatModel);
        when(chatModel.stream(any(Prompt.class))).thenAnswer(inv -> {
            Prompt p = inv.getArgument(0);
            PROMPTS.add(p.getInstructions().stream()
                .map(m -> m.getMessageType() + ":" + m.getText()).collect(Collectors.joining("\n||\n")));
            return Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage("MOCK-ANSWER")))));
        });
        if (jdbc.queryForObject("select count(*) from document_master where filename like 'm0-%'", Integer.class) == 0) {
            String[] docs = {"m0-docA.md", "m0-docB.md", "m0-docC.md"};
            int[] sizes = {6, 6, 3};
            for (int d = 0; d < docs.length; d++) {
                String id = "m0-" + d;
                jdbc.update("insert into document_master(id, filename, file_type, total_chunks, metadata) values (?,?,?,?,'{}'::jsonb)",
                    id, docs[d], "md", sizes[d]);
                for (int i = 0; i < sizes[d]; i++) {
                    String content = "[" + docs[d] + " chunk " + i + "] " + "synthetic filler text. ".repeat(80); // ~1860 chars
                    jdbc.update("insert into document_chunks(document_id, chunk_index, content, embedding, token_count) values (?,?,?,?::vector,?)",
                        id, i, content, lit(unit(seed(docs[d], i))), content.length() / 4);
                }
            }
        }
    }

    @AfterAll
    static void cleanup() {
        if (staticJdbc != null) staticJdbc.update("delete from document_master where filename like 'm0-%'");
    }

    static String sources(String prompt) {
        List<String> out = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\[(m0-doc[ABC]\\.md) chunk (\\d+)\\]").matcher(prompt);
        while (m.find()) out.add(m.group(1).charAt(6) + m.group(2));
        return out.toString();
    }

    @Test @Order(1)
    void similarityScores() throws Exception {
        float[] q = mix(unit(seed("m0-docB.md", 4)), unit(seed("m0-docA.md", 1)), unit(seed("m0-docC.md", 2)));
        List<ChunkResult> r = retrieval.searchSimilarChunks(q, 6);
        r.forEach(c -> System.out.printf("M0RET|search|%s#%d distance=%.4f similarity=%.4f%n", c.getFilename(), c.getChunkIndex(), c.getDistance(), c.getSimilarity()));
        List<ChunkResult> self = retrieval.searchSimilarChunks(unit(seed("m0-docA.md", 0)), 1);
        System.out.printf("M0RET|selfMatch|%s#%d similarity=%.4f%n", self.get(0).getFilename(), self.get(0).getChunkIndex(), self.get(0).getSimilarity());
    }

    @Test @Order(2)
    void basicVsEnhancedContext() throws Exception {
        float[] q = mix(unit(seed("m0-docB.md", 4)), unit(seed("m0-docA.md", 1)), unit(seed("m0-docC.md", 2)));
        when(embeddingService.generateEmbedding(anyString())).thenReturn(q);

        clearInvocations(retrieval);
        ragService.generateResponse("q1");
        String basic = PROMPTS.get(PROMPTS.size() - 1);
        System.out.println("M0RET|basic|contextChars=" + basic.length() + "|chunksInPromptOrder=" + sources(basic)
            + "|findChunkByIndexCalls=" + countCalls("findChunkByIndex"));

        clearInvocations(retrieval);
        enhancedRagService.generateResponse("q1");
        String enhanced = PROMPTS.get(PROMPTS.size() - 1);
        System.out.println("M0RET|enhanced|contextChars=" + enhanced.length() + "|chunksInPromptOrder=" + sources(enhanced)
            + "|searchCalls=" + countCalls("searchSimilarChunks") + "|findChunkByIndexCalls=" + countCalls("findChunkByIndex"));
        System.out.println("M0RET|enhanced|containsAllMatchedChunks(B4,A1,C2)=" +
            (sources(enhanced).contains("B4") && sources(enhanced).contains("A1") && sources(enhanced).contains("C2")));
        System.out.println("M0RET|systemPromptHead=" + enhanced.substring(0, Math.min(330, enhanced.length())).replace("\n", "\\n"));
    }

    long countCalls(String method) {
        return mockingDetails(retrieval).getInvocations().stream().filter(i -> i.getMethod().getName().equals(method)).count();
    }

    @Test @Order(3)
    void errorClassification() throws Exception {
        // (a) genuinely no relevant evidence
        when(embeddingService.generateEmbedding(anyString())).thenReturn(unit(424242L));
        ragService.generateResponse("unanswerable question");
        String noEvidence = PROMPTS.get(PROMPTS.size() - 1);
        // (b) embedding provider failure
        when(embeddingService.generateEmbedding(anyString())).thenThrow(new IOException("simulated 503 from embedding provider"));
        ragService.generateResponse("unanswerable question");
        String embFail = PROMPTS.get(PROMPTS.size() - 1);
        // (c) database unavailable
        reset(embeddingService);
        when(embeddingService.generateEmbedding(anyString())).thenReturn(unit(seed("m0-docA.md", 0)));
        doThrow(new DataAccessResourceFailureException("simulated: connection refused"))
            .when(retrieval).searchSimilarChunks(any(), anyInt());
        ragService.generateResponse("unanswerable question");
        String dbFail = PROMPTS.get(PROMPTS.size() - 1);
        enhancedRagService.generateResponse("unanswerable question");
        String dbFailEnh = PROMPTS.get(PROMPTS.size() - 1);
        reset(retrieval);
        System.out.println("M0RET|noEvidencePrompt=" + noEvidence.replace("\n", "\\n"));
        System.out.println("M0RET|embeddingFailurePromptIdenticalToNoEvidence=" + noEvidence.equals(embFail));
        System.out.println("M0RET|dbFailurePromptIdenticalToNoEvidence=" + noEvidence.equals(dbFail));
        System.out.println("M0RET|enhancedDbFailurePrompt=" + dbFailEnh.replace("\n", "\\n"));
        System.out.println("M0RET|llmCallsMadeForTheseFourRequests=" + PROMPTS.size());
    }

    @Test @Order(4)
    void httpContracts() throws Exception {
        when(embeddingService.generateEmbedding(anyString())).thenThrow(new IOException("simulated provider outage"));
        ResponseEntity<Map> r1 = http.postForEntity("/api/rag/v1/ask", Map.of("query", "anything"), Map.class);
        System.out.println("M0RET|http|POST /ask with embedding outage -> " + r1.getStatusCode().value() + " " + r1.getBody());

        reset(chatModel);
        when(chatModel.stream(any(Prompt.class))).thenThrow(new RuntimeException("simulated generation provider failure: 429 quota"));
        reset(embeddingService);
        when(embeddingService.generateEmbedding(anyString())).thenReturn(unit(seed("m0-docA.md", 0)));
        ResponseEntity<Map> r2 = http.postForEntity("/api/rag/v1/ask", Map.of("query", "anything"), Map.class);
        System.out.println("M0RET|http|POST /ask with chat outage -> " + r2.getStatusCode().value() + " " + r2.getBody());

        ResponseEntity<Map> r3 = http.postForEntity("/api/rag/v1/ask", Map.of("query", ""), Map.class);
        System.out.println("M0RET|http|POST /ask empty -> " + r3.getStatusCode().value() + " " + r3.getBody());
        ResponseEntity<Map> r3b = http.postForEntity("/api/rag/v1/ask", Map.of("query", "   "), Map.class);
        System.out.println("M0RET|http|POST /ask whitespace -> " + r3b.getStatusCode().value());
        ResponseEntity<String> r4 = http.getForEntity("/api/debug/config", String.class);
        System.out.println("M0RET|http|GET /api/debug/config (no auth) -> " + r4.getStatusCode().value() + " " + r4.getBody());
        ResponseEntity<String> r5 = http.getForEntity("/api/rag/v1/health", String.class);
        System.out.println("M0RET|http|GET /health -> " + r5.getStatusCode().value() + " " + r5.getBody());
        ResponseEntity<String> r6 = http.getForEntity("/actuator/health", String.class);
        System.out.println("M0RET|http|GET /actuator/health -> " + r6.getStatusCode().value());

        HttpHeaders h = new HttpHeaders();
        h.setOrigin("http://localhost:4200");
        h.setAccessControlRequestMethod(HttpMethod.POST);
        ResponseEntity<String> c1 = http.exchange("/api/rag/v1/ask", HttpMethod.OPTIONS, new HttpEntity<>(h), String.class);
        System.out.println("M0RET|cors|preflight POST /ask from :4200 -> " + c1.getStatusCode().value() + " ACAO=" + c1.getHeaders().getAccessControlAllowOrigin());
        HttpHeaders h2 = new HttpHeaders();
        h2.setOrigin("http://localhost:4200");
        h2.setAccessControlRequestMethod(HttpMethod.GET);
        ResponseEntity<String> c2 = http.exchange("/api/rag/v1/ask-enhanced", HttpMethod.OPTIONS, new HttpEntity<>(h2), String.class);
        System.out.println("M0RET|cors|preflight GET /ask-enhanced from :4200 -> " + c2.getStatusCode().value());
        HttpHeaders h3 = new HttpHeaders();
        h3.setOrigin("http://evil.example");
        h3.setAccessControlRequestMethod(HttpMethod.POST);
        ResponseEntity<String> c3 = http.exchange("/api/rag/v1/ask", HttpMethod.OPTIONS, new HttpEntity<>(h3), String.class);
        System.out.println("M0RET|cors|preflight POST /ask from evil.example -> " + c3.getStatusCode().value());
    }
}
