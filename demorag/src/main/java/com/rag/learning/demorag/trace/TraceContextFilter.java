package com.rag.learning.demorag.trace;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Trace identity of an API request (ADR-0006 §2, AC-M3.1-03): accepts a valid incoming {@code traceparent}
 * and continues its trace with a new span of this service, otherwise starts a new trace. The trace id goes to
 * the MDC ({@code traceId}), the {@code traceparent} and {@code X-Trace-Id} response headers and the request,
 * where {@link #of(HttpServletRequest)} reads it. Runs right after the correlation-id filter, before
 * authentication, so rejected requests carry a trace id too.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class TraceContextFilter extends OncePerRequestFilter {

    public static final String HEADER = "traceparent";
    public static final String TRACE_ID_HEADER = "X-Trace-Id";
    public static final String ATTRIBUTE = TraceContextFilter.class.getName() + ".context";
    public static final String MDC_KEY = "traceId";

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(request.getContextPath() + "/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        TraceParent incoming = TraceParent.parse(request.getHeader(HEADER));
        TraceParent context = incoming == null ? TraceParent.newTrace() : incoming.child();
        request.setAttribute(ATTRIBUTE, context);
        response.setHeader(HEADER, context.header());
        response.setHeader(TRACE_ID_HEADER, context.traceId());
        MDC.put(MDC_KEY, context.traceId());
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_KEY);
        }
    }

    /** The trace context of the request (set by this filter), or a new one outside an API request. */
    public static TraceParent of(HttpServletRequest request) {
        Object value = request == null ? null : request.getAttribute(ATTRIBUTE);
        return value instanceof TraceParent t ? t : TraceParent.newTrace();
    }
}
