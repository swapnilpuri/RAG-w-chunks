package com.rag.learning.demorag.architecture;

import com.rag.learning.demorag.api.RagStatus;
import com.rag.learning.demorag.service.RagAnswer;
import com.rag.learning.demorag.service.RagQuery;
import com.rag.learning.demorag.strategy.RetrievalStrategy;
import com.rag.learning.demorag.strategy.StrategyRegistry;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import com.rag.learning.demorag.support.RecordingTraceStore;
import com.rag.learning.demorag.trace.TraceStore;
import com.rag.learning.demorag.trace.TraceWriter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * NFR-EXT-001 (ADR-0003 §4, ADR-0005 §5): a retrieval strategy is added by declaring a {@link RetrievalStrategy}
 * bean. This test declares one from test code only and shows that it is versioned, runs through the unchanged
 * v1 API and is traced with its version, and that the orchestration code names no concrete strategy.
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
class StrategyExtensionArchitectureTest {

    static final AtomicReference<RagQuery> RECEIVED = new AtomicReference<>();

    /** A sample extension: no production code knows it. */
    @TestConfiguration
    static class SampleExtension {
        @Bean
        RetrievalStrategy sampleExtensionStrategy() {
            return new RetrievalStrategy() {
                @Override public String name() { return "sample-extension"; }
                @Override public String legacyId() { return "sample-extension-v1"; }
                @Override public String type() { return "SAMPLE"; }
                @Override public Map<String, Object> parameters() { return Map.of("echo", true); }

                @Override
                public RagAnswer answer(RagQuery query) {
                    RECEIVED.set(query);
                    return new RagAnswer(RagStatus.NO_EVIDENCE, "sample: " + query.query(), legacyId(), List.of(),
                            null, null);
                }
            };
        }
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper jsonMapper;
    @Autowired
    private StrategyRegistry registry;
    @Autowired
    private TraceStore traceStore;
    @Autowired
    private TraceWriter traceWriter;

    @Test
    void aStrategyDeclaredOnlyInTestCodeRunsThroughTheV1ApiByNameAndByVersion() throws Exception {
        StrategyRegistry.Entry entry = registry.resolve("sample-extension");
        assertThat(entry.configId()).matches("strategy:sample-extension:[0-9a-f]{16}");
        assertThat(registry.entries()).extracting(StrategyRegistry.Entry::name)
                .contains("baseline-dense", "baseline-adjacent", "sample-extension");
        for (String selector : new String[] {"sample-extension", entry.configId()}) {
            Map<String, Object> body = ask("{\"query\":\"hello\",\"strategy\":\"" + selector + "\",\"knowledgeBaseIds\":[\"kb-a\"]}");
            assertThat(body).containsEntry("response", "sample: hello").containsEntry("service", "sample-extension")
                    .containsEntry("strategyId", "sample-extension-v1").containsEntry("strategy", "sample-extension")
                    .containsEntry("strategyConfigId", entry.configId()).containsEntry("status", "NO_EVIDENCE");
            assertThat(RECEIVED.get().knowledgeBaseIds()).as("the request scope reaches the strategy").containsExactly("kb-a");
        }
        traceWriter.flush(2000);
        assertThat(((RecordingTraceStore) traceStore).stored()).as("traced with the exact version")
                .anySatisfy(s -> assertThat(s.trace().strategyConfigId()).isEqualTo(entry.configId()));
    }

    @Test
    void aStrategyThatDoesNotStreamStillWorksOnTheStreamingEndpoint() throws Exception {
        var result = mvc.perform(post("/api/rag/v1/ask/stream").contentType(MediaType.APPLICATION_JSON)
                .content("{\"query\":\"hi\",\"strategy\":\"sample-extension\"}")).andReturn();
        long deadline = System.currentTimeMillis() + 10_000;
        String text = "";
        while (!text.contains("event:done") && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
            text = result.getResponse().getContentAsString();
        }
        assertThat(text).contains("event:meta", "\"strategy\":\"sample-extension\"", "event:token",
                "\"text\":\"sample: hi\"", "event:done");
    }

    @Test
    void theBuiltInRoutesReportTheirRegistryIdentity() throws Exception {
        Map<String, Object> body = ask("{\"query\":\"hello\",\"strategy\":\"sample-extension\"}");
        assertThat(body.get("strategyConfigId")).isNotEqualTo(registry.resolve("baseline-dense").configId());
        assertThat(registry.resolve("baseline-dense").strategy().legacyId()).isEqualTo("basic-v1");
        assertThat(registry.resolve("baseline-adjacent").strategy().legacyId()).isEqualTo("enhanced-v1");
    }

    @Test
    void anUnknownOrAmbiguousStrategyIsRefusedBeforeAnyCall() throws Exception {
        RECEIVED.set(null);
        for (String content : new String[] {"{\"query\":\"q\",\"strategy\":\"nope\"}",
                "{\"query\":\"q\",\"strategy\":\"sample-extension\",\"enhanced\":true}",
                "{\"query\":\"q\",\"strategy\":7}"}) {
            String problem = mvc.perform(post("/api/rag/v1/ask").contentType(MediaType.APPLICATION_JSON).content(content))
                    .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
            assertThat(problem).as(content).contains("INVALID_REQUEST");
        }
        assertThat(RECEIVED.get()).isNull();
        String problem = mvc.perform(post("/api/rag/v1/retrieve").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"q\",\"strategy\":\"sample-extension\"}"))
                .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertThat(problem).as("a strategy without a retrieval-only mode refuses it").contains("INVALID_REQUEST");
        assertThat(RECEIVED.get()).isNull();
    }

    @Test
    void theOrchestrationCodeNamesNoConcreteStrategy() throws IOException {
        Path main = Path.of(System.getProperty("hermetic.module.basedir", "."), "src", "main", "java", "com", "rag",
                "learning", "demorag");
        for (Path file : List.of(main.resolve("strategy/StrategyExecutor.java"), main.resolve("strategy/StrategyRegistry.java"),
                main.resolve("controller/RagController.java"))) {
            String source = Files.readString(file);
            assertThat(source).as(file.getFileName().toString())
                    .doesNotContainPattern("\\b(Enhanced)?RagService\\b").doesNotContainPattern("\\bRagPipeline\\b")
                    .doesNotContain("Builtin");
        }
    }

    private Map<String, Object> ask(String content) throws Exception {
        String json = mvc.perform(post("/api/rag/v1/ask").contentType(MediaType.APPLICATION_JSON).content(content))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        @SuppressWarnings("unchecked")
        Map<String, Object> body = jsonMapper.readValue(json, Map.class);
        return body;
    }
}
