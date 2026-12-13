package com.rag.learning.demorag.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * {@code audit_event} rows, inserted as the query role, which has INSERT and SELECT only on the table (V5): an
 * entry can be neither changed nor removed by the application.
 */
@Component
public class JdbcAuditLog implements AuditLog {

    static final String INSERT_SQL = "INSERT INTO audit_event (subject, action, target, outcome, correlation_id, "
            + "trace_id, details) VALUES (?, ?, ?, ?, ?, ?, CAST(? AS jsonb))";
    static final String LIST_SQL = "SELECT id, occurred_at, subject, action, target, outcome, correlation_id, trace_id, "
            + "details::text AS details FROM audit_event WHERE (CAST(? AS timestamptz) IS NULL OR occurred_at < CAST(? AS timestamptz)) "
            + "ORDER BY occurred_at DESC, id DESC LIMIT ?";

    private final JdbcTemplate jdbc;
    private final ObjectMapper json = new ObjectMapper();

    public JdbcAuditLog(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void record(AuditEvent e) {
        String details;
        try {
            details = json.writeValueAsString(e.details());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("audit details cannot be serialised", ex);
        }
        jdbc.update(INSERT_SQL, e.subject(), e.action(), e.target(), e.outcome().name(), e.correlationId(),
                e.traceId(), details);
    }

    @Override
    public List<Map<String, Object>> list(int limit, String before) {
        return jdbc.queryForList(LIST_SQL, before, before, limit);
    }
}
