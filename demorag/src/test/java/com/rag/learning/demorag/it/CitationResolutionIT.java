package com.rag.learning.demorag.it;

import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.db.it.SyntheticCorpus;
import com.rag.learning.demorag.service.EmbeddingService;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import reactor.core.publisher.Flux;
import tools.jackson.databind.ObjectMapper;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * AC-M3.1-04 (FR-CHK-014, ADR-0005 §6-§7): against a disposable, migrated PostgreSQL 17 database read by
 * rag_reader. Every source of an answer names a stored chunk, and every one resolves through
 * {@code /api/rag/v1/citations/{chunkId}}: chunks stored with offsets resolve to exactly
 * {@code canonical.substring(start, end)}; chunks stored before V4 (no offsets) are reported UNAVAILABLE, never
 * as resolved. The retrieval-only endpoint returns the same evidence without a generation call. A chunk outside
 * the caller's scope is the same 404 as a missing one. Generated vectors only; the models are Mockito mocks.
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
class CitationResolutionIT {

    static final int DIM = SchemaContract.EMBEDDING_DIMENSIONS;
    static final long SEED = 27_182_818L;
    static final float[] QUERY = EvidenceAssemblyIT.unit(SyntheticCorpus.vector(SEED, 0, DIM));
    /** The canonical text of the "guide" document; its chunks are exact, overlapping slices of it. */
    static final String CANONICAL = String.join("\n", List.of(
            "Citations name stored spans.", "Each chunk is an exact slice of the canonical text.",
            "Offsets count UTF-16 code units: Ünïcødé ✓ and 'quotes' included.", "Overlap repeats a short tail.",
            "The last chunk ends at the end of the text."));
    /** [start, end) of each guide chunk. */
    static final List<int[]> SPANS = spans();
    private static String database;

    static List<int[]> spans() {
        List<int[]> spans = new ArrayList<>();
        int size = 60;
        int overlap = 12;
        for (int start = 0; start < CANONICAL.length(); start += size - overlap) {
            int end = Math.min(CANONICAL.length(), start + size);
            spans.add(new int[] {start, end});
            if (end == CANONICAL.length()) {
                break;
            }
        }
        return spans;
    }

    @DynamicPropertySource
    static void disposableDatabase(DynamicPropertyRegistry registry) throws Exception {
        DisposablePostgres.require(Server.PG17);
        database = DisposablePostgres.freshMigratedDatabase("citations");
        try (Connection c = DisposablePostgres.connect(database, SchemaContract.ROLE_INGEST)) {
            insertDocument(c, "guide", SPANS.size());
            int n = 1;
            for (int i = 0; i < SPANS.size(); i++, n++) {
                int[] span = SPANS.get(i);
                insertChunk(c, "guide", i, CANONICAL.substring(span[0], span[1]), (long) span[0], (long) span[1], n);
            }
            insertDocument(c, "old", 2);
            for (int i = 0; i < 2; i++, n++) {
                insertChunk(c, "old", i, "A chunk stored before migration V4, number " + i + ".", null, null, n);
            }
            insertDocument(c, "secret", 1);
            insertChunk(c, "secret", 0, "Restricted text that no anonymous caller may cite.", 0L, 50L, n);
        }
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement()) {
            s.execute("INSERT INTO knowledge_base (id, name, visibility, created_by) VALUES "
                    + "('kb-sec', 'Security', 'RESTRICTED', 'migration:test')");
            s.execute("UPDATE document_master SET kb_id = 'kb-sec' WHERE id = 'secret'");
        }
        registry.add("spring.datasource.url", () -> DisposablePostgres.url(Server.PG17, database));
        registry.add("spring.datasource.username", () -> SchemaContract.ROLE_READER);
        registry.add("spring.datasource.password", () -> DisposablePostgres.rolePassword(SchemaContract.ROLE_READER));
        registry.add("rag.database.schema-validation.enabled", () -> "true");
        registry.add("rag.retrieval.top-k", () -> "10");
        registry.add("rag.retrieval.similarity-threshold", () -> "-1.0");
        // ADR-0009: the test doubles stand in for the configured models; doubles cost nothing (not real prices).
        registry.add("rag.pricing.models", () -> "gemini-2.5-flash:0:0,gemini-embedding-001:0:0");
    }

    @AfterAll
    static void dropDatabases() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    private static void insertDocument(Connection c, String id, int chunks) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO document_master (id, filename, file_type, total_chunks, status) VALUES (?, ?, 'md', ?, 'READY')")) {
            ps.setString(1, id);
            ps.setString(2, id + ".md");
            ps.setInt(3, chunks);
            ps.executeUpdate();
        }
    }

    private static void insertChunk(Connection c, String doc, int index, String content, Long start, Long end, int n)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO document_chunks (id, document_id, chunk_index, content, "
                + "embedding, embedding_profile_key, source_start, source_end) VALUES (?, ?, ?, ?, ?, (SELECT content_key "
                + "FROM rag_config_version WHERE kind = 'EMBEDDING' AND name = 'legacy-unversioned'), ?, ?)")) {
            ps.setString(1, doc + "-" + index);
            ps.setString(2, doc);
            ps.setInt(3, index);
            ps.setString(4, content);
            ps.setObject(5, SyntheticCorpus.pg("vector", EvidenceAssemblyIT.unit(SyntheticCorpus.vector(SEED, n, DIM))));
            ps.setObject(6, start);
            ps.setObject(7, end);
            ps.executeUpdate();
        }
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private EmbeddingService embeddingService;
    @Autowired
    private GoogleGenAiChatModel chatModel;

    @BeforeEach
    void models() throws Exception {
        reset(embeddingService, chatModel);
        when(embeddingService.generateEmbedding(anyString())).thenReturn(QUERY);
        when(chatModel.stream(any(Prompt.class))).thenReturn(
                Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage("synthetic answer [1]"))))));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> postJson(String path, String body) throws Exception {
        String text = mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse().getContentAsString();
        return json.readValue(text, Map.class);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> citation(String chunkId, int expectedStatus) throws Exception {
        var response = mvc.perform(get("/api/rag/v1/citations/{id}", chunkId)).andReturn().getResponse();
        assertThat(response.getStatus()).as(chunkId).isEqualTo(expectedStatus);
        return json.readValue(response.getContentAsString(), Map.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void everySourceOfAnAnswerResolvesToItsStoredSpan() throws Exception {
        Map<String, Object> answer = postJson("/api/rag/v1/ask", "{\"query\":\"how are citations resolved?\"}");
        List<Map<String, Object>> sources = (List<Map<String, Object>>) answer.get("sources");
        assertThat(sources).as("every guide and pre-V4 chunk is evidence").hasSize(SPANS.size() + 2);
        int resolved = 0;
        int unavailable = 0;
        for (Map<String, Object> source : sources) {
            String chunkId = (String) source.get("chunkId");
            assertThat(chunkId).as("every source names its chunk").isNotNull();
            Map<String, Object> cited = citation(chunkId, 200);
            assertThat(cited).containsEntry("chunkId", chunkId).containsEntry("documentId", source.get("documentId"))
                    .containsEntry("chunkIndex", source.get("chunkIndex")).containsEntry("spanStatus", source.get("spanStatus"));
            String text = (String) cited.get("text");
            if (chunkId.startsWith("guide-")) {
                int[] span = SPANS.get((Integer) source.get("chunkIndex"));
                assertThat(cited).containsEntry("spanStatus", "RESOLVED").containsEntry("knowledgeBaseId", "kb-default");
                assertThat(((Number) cited.get("sourceStart")).intValue()).isEqualTo(span[0]);
                assertThat(((Number) cited.get("sourceEnd")).intValue()).isEqualTo(span[1]);
                assertThat(((Number) source.get("sourceStart")).intValue()).isEqualTo(span[0]);
                assertThat(text).as("the citation is the exact canonical slice")
                        .isEqualTo(CANONICAL.substring(span[0], span[1]));
                resolved++;
            } else {
                assertThat(cited).containsEntry("spanStatus", "UNAVAILABLE").doesNotContainKeys("sourceStart", "sourceEnd");
                assertThat(source).doesNotContainKeys("sourceStart", "sourceEnd");
                assertThat(text).startsWith("A chunk stored before migration V4");
                unavailable++;
            }
        }
        assertThat(resolved).isEqualTo(SPANS.size());
        assertThat(unavailable).as("pre-V4 rows are counted separately, never as resolved").isEqualTo(2);
    }

    @Test
    @SuppressWarnings("unchecked")
    void retrievalOnlyReturnsTheSameEvidenceWithoutAGenerationCall() throws Exception {
        Map<String, Object> answer = postJson("/api/rag/v1/ask", "{\"query\":\"how are citations resolved?\"}");
        reset(chatModel);
        Map<String, Object> retrieved = postJson("/api/rag/v1/retrieve", "{\"query\":\"how are citations resolved?\"}");
        verify(chatModel, never()).stream(any(Prompt.class));
        verify(chatModel, never()).call(any(Prompt.class));
        assertThat(retrieved).containsEntry("status", "RETRIEVED").containsEntry("strategy", "baseline-dense")
                .containsEntry("strategyConfigId", answer.get("strategyConfigId")).containsEntry("strategyId", "basic-v1");
        List<Map<String, Object>> evidence = (List<Map<String, Object>>) retrieved.get("evidence");
        List<Object> answerIds = ((List<Map<String, Object>>) answer.get("sources")).stream().map(s -> s.get("chunkId")).toList();
        assertThat(evidence).extracting(e -> e.get("chunkId")).as("one execution path").containsExactlyElementsOf(answerIds);
        Map<String, String> texts = new LinkedHashMap<>();
        for (Map<String, Object> e : evidence) {
            texts.put((String) e.get("chunkId"), (String) e.get("text"));
            assertThat(citation((String) e.get("chunkId"), 200).get("text")).isEqualTo(e.get("text"));
        }
        assertThat(texts).doesNotContainKey("secret-0");
    }

    @Test
    void aChunkOutsideTheScopeIsTheSameNotFoundAsAMissingOne() throws Exception {
        Map<String, Object> outside = citation("secret-0", 404);
        Map<String, Object> missing = citation("no-such-chunk", 404);
        assertThat(outside).containsEntry("errorCode", "NOT_FOUND").containsEntry("detail", missing.get("detail"));
        assertThat(mvc.perform(get("/api/rag/v1/citations/{id}", "x".repeat(201))).andReturn().getResponse().getStatus())
                .isEqualTo(404);
        Map<String, Object> retrieved = postJson("/api/rag/v1/retrieve",
                "{\"query\":\"restricted\",\"knowledgeBaseIds\":[\"kb-sec\"]}");
        assertThat(retrieved).as("a forbidden knowledge base is an empty scope").containsEntry("status", "NO_EVIDENCE");
    }
}
