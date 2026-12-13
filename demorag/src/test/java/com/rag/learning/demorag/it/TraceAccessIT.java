package com.rag.learning.demorag.it;

import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.demorag.api.RagStatus;
import com.rag.learning.demorag.service.ChunkResult;
import com.rag.learning.demorag.service.ContextBuilder;
import com.rag.learning.demorag.service.RagAnswer;
import com.rag.learning.demorag.service.RagService;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import com.rag.learning.demorag.support.RagQueryMatchers;
import com.rag.learning.demorag.trace.TraceRepository;
import com.rag.learning.demorag.trace.TraceWriter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.rag.learning.demorag.strategy.StrategyRegistry;
import com.rag.learning.demorag.trace.JdbcTraceStore;
import com.rag.learning.demorag.trace.TraceStore;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Execution-trace access (ADR-0006 §5, AC-M3.1-03, THREAT_MODEL T-13) through the real filter chain against a
 * disposable, migrated PostgreSQL 17 database read by rag_reader. A traced question is written asynchronously,
 * REDACTED by default (no query or answer text stored or returned); its owner and an administrator can read it;
 * any other principal gets exactly the NOT_FOUND of a missing trace; listings show only the caller's own traces;
 * the bounded purge never removes recent traces. The RAG service is a mock: no retrieval or model call.
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
class TraceAccessIT {

    static final String KEY_ALICE = "trace-it-key-alice-0123456789abcdef";
    static final String KEY_BOB = "trace-it-key-bob-0123456789abcdef";
    static final String KEY_ADMIN = "trace-it-key-admin-0123456789abcdef";
    static final String SECRET_QUERY = "what is the salary of employee 4711";
    static final String SECRET_ANSWER = "the salary is confidential-answer-text";

    private static String database;

    /** The subject the API-key filter derives from a key (the first 8 hex digits of its SHA-256). */
    static String subject(String key) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return "apikey:key-" + HexFormat.of().formatHex(hash, 0, 4);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void disposableDatabase(DynamicPropertyRegistry registry) throws Exception {
        DisposablePostgres.require(Server.PG17);
        database = DisposablePostgres.freshMigratedDatabase("trace_access");
        registry.add("spring.datasource.url", () -> DisposablePostgres.url(Server.PG17, database));
        registry.add("spring.datasource.username", () -> SchemaContract.ROLE_READER);
        registry.add("spring.datasource.password", () -> DisposablePostgres.rolePassword(SchemaContract.ROLE_READER));
        registry.add("rag.database.schema-validation.enabled", () -> "true");
        registry.add("rag.security.enabled", () -> "true");
        registry.add("rag.security.api-keys", () -> KEY_ALICE + "," + KEY_BOB + "," + KEY_ADMIN);
        registry.add("rag.security.rate-limit.requests-per-minute", () -> "1000");
        registry.add("rag.security.daily-call-budget", () -> "1000");
        registry.add("rag.access.bootstrap-admins", () -> subject(KEY_ADMIN));
        registry.add("rag.trace.enabled", () -> "true");
        registry.add("rag.trace.sample-rate", () -> "1.0");
    }

    @AfterAll
    static void dropDatabases() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private TraceWriter writer;

    @Autowired
    private TraceRepository repository;

    @Autowired
    private StrategyRegistry strategies;

    @Autowired
    private TraceStore traceStore;

    @MockitoBean
    private RagService ragService;

    private String askAs(String key) throws Exception {
        ChunkResult chunk = new ChunkResult();
        chunk.setId("chunk-1");
        chunk.setDocumentId("doc-1");
        chunk.setFilename("policy.md");
        chunk.setFileType("md");
        chunk.setChunkIndex(0);
        chunk.setDistance(0.2);
        when(ragService.answer(RagQueryMatchers.anyQuery())).thenReturn(new RagAnswer(RagStatus.ANSWERED, SECRET_ANSWER,
                "basic-v1", List.of(new ContextBuilder.Item(1, ContextBuilder.Kind.MATCH, 1, chunk)), null, null));
        MvcResult result = mvc.perform(get("/api/rag/v1/ask").param("query", SECRET_QUERY).header("X-API-Key", key))
                .andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        String traceId = (String) body(result).get("traceId");
        assertThat(traceId).matches("[0-9a-f]{32}").isEqualTo(result.getResponse().getHeader("X-Trace-Id"));
        writer.flush(5_000);
        assertThat(repository.find(traceId)).as("written asynchronously").isNotNull();
        return traceId;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> body(MvcResult result) throws Exception {
        return json.readValue(result.getResponse().getContentAsString(), Map.class);
    }

    private MvcResult read(String path, String key) throws Exception {
        return mvc.perform(get(path).header("X-API-Key", key)).andReturn();
    }

    @Test
    @SuppressWarnings("unchecked")
    void theOwnerReadsARedactedTraceWithItsSteps() throws Exception {
        String traceId = askAs(KEY_ALICE);
        MvcResult result = read("/api/rag/v1/traces/" + traceId, KEY_ALICE);
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        String text = result.getResponse().getContentAsString();
        assertThat(text).as("REDACTED stores neither query nor answer text").doesNotContain(SECRET_QUERY, SECRET_ANSWER);
        Map<String, Object> trace = body(result);
        assertThat(trace).containsEntry("traceId", traceId).containsEntry("subject", subject(KEY_ALICE))
                .containsEntry("capture", "REDACTED").containsEntry("status", "ANSWERED");
        Map<String, Object> request = (Map<String, Object>) trace.get("request");
        assertThat(request).containsEntry("queryLength", SECRET_QUERY.length()).containsKey("querySha256")
                .doesNotContainKey("query");
        Map<String, Object> response = (Map<String, Object>) trace.get("response");
        assertThat(response).containsEntry("sourceChunkIds", List.of("chunk-1")).doesNotContainKey("answer");
        assertThat((List<?>) trace.get("steps")).isNotNull();
    }

    @Test
    void theTraceNamesTheExactStrategyVersionAndThatVersionIsRegistered() throws Exception {
        String traceId = askAs(KEY_ALICE);
        StrategyRegistry.Entry dense = strategies.resolve("baseline-dense");
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement();
             java.sql.ResultSet rs = s.executeQuery("SELECT t.strategy_config_id, t.embedding_profile_id, r.kind, r.body, "
                     + "p.kind FROM rag_trace t LEFT JOIN rag_config_version r ON r.id = t.strategy_config_id "
                     + "LEFT JOIN rag_config_version p ON p.id = t.embedding_profile_id WHERE t.trace_id = '" + traceId + "'")) {
            assertThat(rs.next()).isTrue();
            assertThat(rs.getString(1)).isEqualTo(dense.configId());
            assertThat(rs.getString(2)).isEqualTo(dense.embeddingProfileId());
            assertThat(rs.getString(3)).as("registered before the trace was written").isEqualTo("STRATEGY");
            assertThat(rs.getString(4)).isEqualTo(dense.version().canonicalBody());
            assertThat(rs.getString(5)).as("its embedding profile too").isEqualTo("EMBEDDING");
        }
        assertThat(traceStore).as("database tests keep the JDBC store").isInstanceOf(JdbcTraceStore.class);
    }

    @Test
    void anotherPrincipalCannotTellSomeoneElsesTraceFromAMissingOne() throws Exception {
        String traceId = askAs(KEY_ALICE);
        MvcResult others = read("/api/rag/v1/traces/" + traceId, KEY_BOB);
        MvcResult missing = read("/api/rag/v1/traces/" + "e".repeat(32), KEY_BOB);
        MvcResult malformed = read("/api/rag/v1/traces/not-a-trace-id", KEY_BOB);
        for (MvcResult result : List.of(others, missing, malformed)) {
            assertThat(result.getResponse().getStatus()).isEqualTo(404);
            assertThat(body(result)).containsEntry("errorCode", "NOT_FOUND").containsEntry("detail", body(missing).get("detail"));
            assertThat(result.getResponse().getContentAsString()).doesNotContain(SECRET_QUERY, subject(KEY_ALICE));
        }
        assertThat(read("/api/rag/v1/traces/" + traceId, KEY_ADMIN).getResponse().getStatus())
                .as("an administrator may read every trace").isEqualTo(200);
        assertThat(mvc.perform(get("/api/rag/v1/traces/" + traceId)).andReturn().getResponse().getStatus())
                .as("no key, no trace").isEqualTo(401);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listingsShowOnlyTheCallersOwnTraces() throws Exception {
        String alices = askAs(KEY_ALICE);
        String bobs = askAs(KEY_BOB);
        List<Map<String, Object>> aliceItems = (List<Map<String, Object>>) body(read("/api/rag/v1/traces?limit=100", KEY_ALICE)).get("items");
        List<Map<String, Object>> bobItems = (List<Map<String, Object>>) body(read("/api/rag/v1/traces?limit=100", KEY_BOB)).get("items");
        assertThat(aliceItems).extracting(i -> i.get("traceId")).contains(alices).doesNotContain(bobs);
        assertThat(bobItems).extracting(i -> i.get("traceId")).contains(bobs).doesNotContain(alices);
        assertThat(read("/api/rag/v1/traces?limit=0", KEY_ALICE).getResponse().getStatus()).isEqualTo(400);
        assertThat(read("/api/rag/v1/traces?before=yesterday", KEY_ALICE).getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    void thePurgeRemovesOnlyTracesOlderThanTheRetentionAndNeverRecentOnes() throws Exception {
        String recent = askAs(KEY_ALICE);
        String old = "d".repeat(32);
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement()) {
            s.execute("INSERT INTO rag_trace (trace_id, subject, endpoint, status, capture, started_at, duration_ms, "
                    + "request, response) VALUES ('" + old + "', 'anonymous', 'ask-basic', 'ANSWERED', 'REDACTED', "
                    + "CURRENT_TIMESTAMP - INTERVAL '40 days', 1, '{}', '{}')");
        }
        assertThat(repository.purge(Duration.ofDays(30))).isGreaterThanOrEqualTo(1);
        assertThat(repository.find(old)).isNull();
        assertThat(repository.find(recent)).isNotNull();
        assertThat(repository.purge(Duration.ZERO)).as("a zero retention is raised to one hour").isZero();
        assertThat(repository.find(recent)).isNotNull();
    }
}
