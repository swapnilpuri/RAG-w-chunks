package com.rag.learning.demorag.compat;

import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.api.RagStatus;
import com.rag.learning.demorag.service.EnhancedRagService;
import com.rag.learning.demorag.service.RagAnswer;
import com.rag.learning.demorag.service.RagPipeline;
import com.rag.learning.demorag.service.RagQuery;
import com.rag.learning.demorag.service.RagService;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Streaming answers (FR-CHAT-005, ADR-0004 §5): the event sequence meta, token..., citations, done (or error),
 * deltas in provider order, the abstention as one delta, validation before the stream, and the time-to-first-token
 * meter. The RAG services are mocks: no retrieval, embedding or model call.
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
class StreamingApiTest {

    record Event(String name, Map<String, Object> data) {
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private MeterRegistry meters;
    @MockitoBean
    private RagService ragService;
    @MockitoBean
    private EnhancedRagService enhancedRagService;

    @SuppressWarnings("unchecked")
    private List<Event> stream(String body) throws Exception {
        MvcResult result = mvc.perform(post("/api/rag/v1/ask/stream").contentType(MediaType.APPLICATION_JSON)
                        .header("X-Correlation-Id", "stream-1").content(body))
                .andExpect(request().asyncStarted()).andReturn();
        long deadline = System.currentTimeMillis() + 10_000;
        String text = "";
        while (System.currentTimeMillis() < deadline) {
            text = result.getResponse().getContentAsString();
            if (text.contains("event:done") || text.contains("event:error")) {
                break;
            }
            Thread.sleep(10);
        }
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
        List<Event> events = new ArrayList<>();
        String name = null;
        for (String line : text.split("\n")) {
            if (line.startsWith("event:")) {
                name = line.substring("event:".length());
            } else if (line.startsWith("data:")) {
                events.add(new Event(name, json.readValue(line.substring("data:".length()), Map.class)));
            }
        }
        return events;
    }

    private static org.mockito.stubbing.Answer<RagAnswer> streaming(RagAnswer answer, String... deltas) {
        return inv -> {
            Consumer<String> tokens = inv.getArgument(1);
            for (String d : deltas) {
                tokens.accept(d);
            }
            return answer;
        };
    }

    @Test
    void theEventsAreMetaTokensInOrderCitationsAndDone() throws Exception {
        doAnswer(streaming(RagApiContractTest.answered("Hello world", "basic-v1"), "Hel", "lo ", "world"))
                .when(ragService).answer(any(RagQuery.class), any());
        double before = meters.find("rag.query.ttft").tag("strategy", "basic").timers().stream().mapToLong(t -> t.count()).sum();
        List<Event> events = stream("{\"query\":\"hi\"}");
        assertThat(events).extracting(Event::name).containsExactly("meta", "token", "token", "token", "citations", "done");
        assertThat(events.get(0).data()).containsEntry("strategy", "baseline-dense").containsEntry("correlationId", "stream-1")
                .containsKey("strategyConfigId");
        assertThat(events.subList(1, 4)).extracting(e -> e.data().get("text")).containsExactly("Hel", "lo ", "world");
        assertThat((List<?>) events.get(4).data().get("sources")).hasSize(1);
        assertThat(events.get(5).data()).containsEntry("status", "ANSWERED").containsEntry("strategyId", "basic-v1")
                .containsKeys("processingTimeMs", "timeToFirstTokenMs");
        double after = meters.find("rag.query.ttft").tag("strategy", "basic").timers().stream().mapToLong(t -> t.count()).sum();
        assertThat(after - before).as("one time-to-first-token sample").isEqualTo(1);
    }

    @Test
    void enhancedRoutesToTheAdjacentStrategy() throws Exception {
        doAnswer(streaming(RagApiContractTest.answered("more", "enhanced-v1"), "more"))
                .when(enhancedRagService).answer(any(RagQuery.class), any());
        List<Event> events = stream("{\"query\":\"hi\",\"enhanced\":true}");
        assertThat(events.get(0).data()).containsEntry("strategy", "baseline-adjacent");
        assertThat(events.get(events.size() - 1).data()).containsEntry("strategyId", "enhanced-v1");
    }

    @Test
    void anAbstentionIsStreamedAsOneDelta() throws Exception {
        when(ragService.answer(any(RagQuery.class), any())).thenReturn(new RagAnswer(RagStatus.NO_EVIDENCE,
                RagPipeline.NO_EVIDENCE_RESPONSE, "basic-v1", List.of(), null, null));
        List<Event> events = stream("{\"query\":\"unknown\"}");
        assertThat(events).extracting(Event::name).containsExactly("meta", "token", "citations", "done");
        assertThat(events.get(1).data()).containsEntry("text", RagPipeline.NO_EVIDENCE_RESPONSE);
        assertThat(events.get(3).data()).containsEntry("status", "NO_EVIDENCE");
    }

    @Test
    void aFailureEndsTheStreamWithAProblemEventAndNoDone() throws Exception {
        when(ragService.answer(any(RagQuery.class), any())).thenThrow(
                new RagPipelineException(RagErrorCode.PROVIDER_TIMEOUT, "The model provider timed out."));
        List<Event> events = stream("{\"query\":\"slow\"}");
        assertThat(events).extracting(Event::name).containsExactly("meta", "error");
        assertThat(events.get(1).data()).containsEntry("errorCode", "PROVIDER_TIMEOUT").containsEntry("status", 504)
                .containsEntry("correlationId", "stream-1").doesNotContainKey("stack");
    }

    @Test
    void anInvalidRequestIsAPlainProblemBeforeAnyStream() throws Exception {
        for (String body : new String[] {"{\"query\":\" \"}", "{\"query\":\"q\",\"strategy\":\"nope\"}",
                "{\"query\":\"q\",\"strategy\":\"baseline-dense\",\"enhanced\":true}"}) {
            String problem = mvc.perform(post("/api/rag/v1/ask/stream").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
            assertThat(problem).as(body).contains("INVALID_REQUEST");
        }
        verifyNoInteractions(ragService, enhancedRagService);
    }
}
