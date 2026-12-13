package com.rag.learning.demorag.audit;

import java.util.Map;

/**
 * One append-only audit entry (ADR-0007 §6, NFR-AUD-001, THREAT_MODEL T-07): who did what to which target, the
 * outcome and the request's correlation and trace ids. {@code details} carries identifiers and flags only, never
 * content.
 */
public record AuditEvent(String subject, String action, String target, Outcome outcome, String correlationId,
                         String traceId, Map<String, Object> details) {

    public enum Outcome { SUCCEEDED, DENIED, FAILED }

    public AuditEvent {
        details = details == null ? Map.of() : Map.copyOf(details);
    }
}
