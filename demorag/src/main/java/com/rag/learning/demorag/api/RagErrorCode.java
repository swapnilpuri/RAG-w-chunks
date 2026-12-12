package com.rag.learning.demorag.api;

import org.springframework.http.HttpStatus;

/**
 * The stable error codes of /api/rag/v1 (HD-06; Batch 2B, DEF-013, SEC-009, AC-M1.3-01). Each code has one
 * HTTP status and one fixed, client-safe description; exception and provider messages are logged with the
 * correlation id and never returned. {@code NO_EVIDENCE} is not an error: it is an abstention
 * ({@link RagStatus#NO_EVIDENCE}, HTTP 200).
 */
public enum RagErrorCode {

    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "The request is invalid."),
    INVALID_CONFIGURATION(HttpStatus.INTERNAL_SERVER_ERROR, "The service is not configured correctly."),
    EMBEDDING_FAILURE(HttpStatus.BAD_GATEWAY, "The embedding provider failed or returned an invalid embedding."),
    RETRIEVAL_FAILURE(HttpStatus.SERVICE_UNAVAILABLE, "Retrieval is temporarily unavailable."),
    DATABASE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "The database is unavailable."),
    PROVIDER_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "The model provider did not respond in time."),
    PROVIDER_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "The model provider is unavailable."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "An internal error occurred."),
    /** M1.4 (SEC-001, HD-11a): no valid API key; also returned for a missing key. */
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "A valid API key is required."),
    /** M1.4 (SEC-001, HD-11a): the per-key request rate limit was exceeded. */
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests; retry later."),
    /** M1.4 (HD-11a): the per-key daily call budget is exhausted until 00:00 UTC. */
    CALL_BUDGET_EXHAUSTED(HttpStatus.TOO_MANY_REQUESTS, "The daily call budget of this API key is exhausted."),
    /** M1.4 (FR-MDL-013): cloud model provider calls are not enabled by configuration. */
    PROVIDER_DISABLED(HttpStatus.SERVICE_UNAVAILABLE, "Model provider calls are disabled by configuration."),
    /** M1.4 (provider budget control): the service-wide daily provider call budget is exhausted. */
    PROVIDER_BUDGET_EXHAUSTED(HttpStatus.SERVICE_UNAVAILABLE, "The daily model provider call budget is exhausted.");

    private final HttpStatus status;
    private final String title;

    RagErrorCode(HttpStatus status, String title) {
        this.status = status;
        this.title = title;
    }

    public HttpStatus status() {
        return status;
    }

    public String title() {
        return title;
    }

    /** The RFC 7807 problem type URI of this code. */
    public String type() {
        return "urn:rag:error:" + name().toLowerCase().replace('_', '-');
    }
}
