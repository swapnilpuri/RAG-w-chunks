package com.rag.learning.demorag.controller;

import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.config.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;

/**
 * RFC 7807 problem details for /api/rag/v1 (HD-06; Batch 2B, SEC-009, AC-M1.3-01). Every error response
 * has {@code type}, {@code title}, {@code status}, {@code detail} (a fixed, client-safe sentence), the stable
 * {@code errorCode} and the {@code correlationId}; the legacy {@code error} and {@code message} fields are
 * kept for existing clients ({@code message} equals {@code detail}). Exception messages, provider payloads
 * and stack traces only go to the log, with the correlation id.
 */
@RestControllerAdvice(assignableTypes = {RagController.class, TraceController.class, CitationController.class,
        AdminController.class, StudioController.class})
@Slf4j
public class RagExceptionHandler {

    static final MediaType PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON;

    @ExceptionHandler(RagPipelineException.class)
    public ResponseEntity<ProblemDetail> pipeline(RagPipelineException e, HttpServletRequest request) {
        if (e.code() == RagErrorCode.INVALID_REQUEST) {
            log.info("Rejected request: {}", e.getMessage());
        } else if (e.code() == RagErrorCode.NOT_FOUND || e.code() == RagErrorCode.FORBIDDEN
                || e.code() == RagErrorCode.BUDGET_EXCEEDED) {
            log.info("Refused request: {}", e.code());
        } else {
            // AC-FR-OBS-012: provider and driver messages can echo the query or evidence, so the default log
            // carries the code and the cause classes only; the full stack is available at DEBUG.
            log.error("RAG request failed: {} (causes: {})", e.code(), causeClasses(e));
            log.debug("RAG request failure detail", e);
        }
        ResponseEntity<ProblemDetail> response = problem(e.code(), e.getMessage(), request);
        if (e.code() == RagErrorCode.BUDGET_EXCEEDED) {
            // FR-MDL-014: the durable budgets reset at 00:00 UTC.
            return ResponseEntity.status(response.getStatusCode()).headers(response.getHeaders())
                    .header(org.springframework.http.HttpHeaders.RETRY_AFTER, Long.toString(secondsUntilUtcMidnight()))
                    .body(response.getBody());
        }
        return response;
    }

    static long secondsUntilUtcMidnight() {
        java.time.Instant now = java.time.Instant.now();
        java.time.Instant midnight = java.time.LocalDate.now(java.time.ZoneOffset.UTC).plusDays(1)
                .atStartOfDay(java.time.ZoneOffset.UTC).toInstant();
        return Math.max(1, java.time.Duration.between(now, midnight).toSeconds());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ProblemDetail> unreadable(HttpMessageNotReadableException e, HttpServletRequest request) {
        log.info("Rejected unreadable request body: {}", e.getClass().getSimpleName());
        return problem(RagErrorCode.INVALID_REQUEST, "The request body is not valid JSON of the form {\"query\": \"...\"}.", request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> unexpected(Exception e, HttpServletRequest request) {
        log.error("Unexpected RAG request failure (causes: {})", causeClasses(e));
        log.debug("Unexpected RAG request failure detail", e);
        return problem(RagErrorCode.INTERNAL_ERROR, RagErrorCode.INTERNAL_ERROR.title(), request);
    }

    /** The exception's class chain, e.g. {@code RagPipelineException <- IllegalStateException}; no messages. */
    static String causeClasses(Throwable e) {
        StringBuilder chain = new StringBuilder();
        java.util.Set<Throwable> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Throwable t = e; t != null && seen.add(t); t = t.getCause()) {
            if (!chain.isEmpty()) {
                chain.append(" <- ");
            }
            chain.append(t.getClass().getSimpleName());
        }
        return chain.toString();
    }

    static ResponseEntity<ProblemDetail> problem(RagErrorCode code, String detail, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setType(URI.create(code.type()));
        problem.setTitle(code.title());
        problem.setProperty("errorCode", code.name());
        problem.setProperty("correlationId", CorrelationIdFilter.of(request));
        problem.setProperty("error", code == RagErrorCode.INVALID_REQUEST ? "Invalid request" : "Failed to process query");
        problem.setProperty("message", detail);
        return ResponseEntity.status(code.status()).contentType(PROBLEM_JSON).body(problem);
    }
}
