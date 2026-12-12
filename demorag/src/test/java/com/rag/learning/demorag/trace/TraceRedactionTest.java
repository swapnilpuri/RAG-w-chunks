package com.rag.learning.demorag.trace;

import com.rag.learning.core.registry.ContentAddressedId;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** ADR-0006 §4, NFR-PRV-003, THREAT_MODEL T-13: what a stored trace may contain per capture mode. */
class TraceRedactionTest {

    static final String QUERY = "QUERY-SECRET what is my salary";
    static final String ANSWER = "ANSWER-SECRET 42";

    static ExecutionTrace trace() {
        TraceRecorder.Step step = new TraceRecorder.Step("retrieve", 1, 2, Map.of("matched", List.of("c-1")));
        return new ExecutionTrace("a".repeat(32), "corr", "apikey:key-0000000a", "ask-basic", "basic-v1", null, null,
                null, "ANSWERED", null, Instant.EPOCH, 3, null, null, null, null, QUERY, List.of("kb-default"), ANSWER,
                List.of("c-1"), List.of(step));
    }

    @Test
    void redactedStoresLengthsAndHashesButNeverTheText() {
        Map<String, Object> request = TraceRedactor.request(trace(), TraceCapture.REDACTED);
        Map<String, Object> response = TraceRedactor.response(trace(), TraceCapture.REDACTED);
        assertThat(request).containsEntry("queryLength", QUERY.length())
                .containsEntry("querySha256", ContentAddressedId.sha256(QUERY)).doesNotContainKey("query");
        assertThat(response).containsEntry("answerSha256", ContentAddressedId.sha256(ANSWER))
                .containsEntry("sourceChunkIds", List.of("c-1")).doesNotContainKey("answer");
        assertThat(request.toString() + response).doesNotContain("SECRET");
        assertThat(TraceRedactor.stepDetail(trace().steps().get(0), TraceCapture.REDACTED)).containsKey("matched");
    }

    @Test
    void noneStoresNothingButTheRowItself() {
        assertThat(TraceRedactor.request(trace(), TraceCapture.NONE)).isEmpty();
        assertThat(TraceRedactor.response(trace(), TraceCapture.NONE)).isEmpty();
        assertThat(TraceRedactor.stepDetail(trace().steps().get(0), TraceCapture.NONE)).isEmpty();
    }

    @Test
    void fullStoresTheText() {
        assertThat(TraceRedactor.request(trace(), TraceCapture.FULL)).containsEntry("query", QUERY);
        assertThat(TraceRedactor.response(trace(), TraceCapture.FULL)).containsEntry("answer", ANSWER);
    }

    @Test
    void theDefaultCaptureIsRedacted() {
        assertThat(new TraceProperties().getCapture()).isEqualTo(TraceCapture.REDACTED);
        assertThat(new TraceProperties().getSampleRate()).isEqualTo(1.0);
        assertThat(new TraceProperties().getRetention()).isEqualTo(java.time.Duration.ofDays(7));
    }
}
