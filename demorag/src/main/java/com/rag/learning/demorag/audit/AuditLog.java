package com.rag.learning.demorag.audit;

/**
 * Appends audit events (ADR-0007 §6). An event is written in the caller's transaction when there is one, so a
 * change and its audit entry commit or roll back together. Production uses {@link JdbcAuditLog}; database-free
 * test contexts substitute an in-memory log.
 */
public interface AuditLog {

    void record(AuditEvent event);

    /**
     * The newest entries first, at most {@code limit}, older than {@code before} (an ISO-8601 instant) when it is
     * given. Each entry has the columns of {@code audit_event}, with {@code details} as JSON text.
     */
    java.util.List<java.util.Map<String, Object>> list(int limit, String before);
}
