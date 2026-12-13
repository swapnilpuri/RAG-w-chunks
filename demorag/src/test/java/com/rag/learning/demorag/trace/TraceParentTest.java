package com.rag.learning.demorag.trace;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/** ADR-0006 §2, AC-M3.1-03: W3C traceparent handling without a tracing library. */
class TraceParentTest {

    static final String VALID = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";

    @Test
    void aValidHeaderIsParsedAndItsTraceContinuedWithANewSpan() {
        TraceParent parsed = TraceParent.parse(VALID);
        assertThat(parsed.traceId()).isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");
        assertThat(parsed.sampled()).isTrue();
        assertThat(parsed.header()).isEqualTo(VALID);
        TraceParent child = parsed.child();
        assertThat(child.traceId()).isEqualTo(parsed.traceId());
        assertThat(child.spanId()).isNotEqualTo(parsed.spanId()).matches("[0-9a-f]{16}");
    }

    @Test
    void invalidHeadersAreRejected() {
        for (String bad : new String[] {null, "", "garbage", VALID.toUpperCase(), "01" + VALID.substring(2),
                "00-" + "0".repeat(32) + "-00f067aa0ba902b7-01", "00-4bf92f3577b34da6a3ce929d0e0e4736-" + "0".repeat(16) + "-01",
                VALID + "-extra", "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-1", VALID.replace('a', 'g'),
                "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01\r\nX-Injected: 1"}) {
            assertThat(TraceParent.parse(bad)).as(String.valueOf(bad)).isNull();
        }
    }

    @Test
    void newTracesAreRandomValidAndSampled() {
        TraceParent a = TraceParent.newTrace();
        TraceParent b = TraceParent.newTrace();
        assertThat(a.traceId()).isNotEqualTo(b.traceId());
        assertThat(TraceParent.parse(a.header())).isEqualTo(a);
    }

    @Test
    void theFilterContinuesAValidTraceAndReplacesAnInvalidOneWithoutEchoingIt() throws Exception {
        TraceContextFilter filter = new TraceContextFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/rag/v1/ask");
        request.addHeader("traceparent", VALID);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        assertThat(response.getHeader("X-Trace-Id")).isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");
        assertThat(response.getHeader("traceparent")).startsWith("00-4bf92f3577b34da6a3ce929d0e0e4736-").endsWith("-01")
                .isNotEqualTo(VALID);
        assertThat(TraceContextFilter.of(request).traceId()).isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");

        MockHttpServletRequest forged = new MockHttpServletRequest("GET", "/api/rag/v1/ask");
        forged.addHeader("traceparent", "00-<script>-x-01");
        MockHttpServletResponse replaced = new MockHttpServletResponse();
        filter.doFilter(forged, replaced, new MockFilterChain());
        assertThat(replaced.getHeader("traceparent")).doesNotContain("script").matches("00-[0-9a-f]{32}-[0-9a-f]{16}-01");
    }
}
