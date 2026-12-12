package com.rag.learning.demorag.trace;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads stored traces (WF-015, WF-025) and purges expired ones through the V4 definer function. */
@Component
public class TraceRepository {

    static final String TRACE_SQL = "SELECT trace_id, correlation_id, subject, endpoint, strategy_config_id, "
            + "embedding_profile_id, model_config_id, prompt_version_id, status, error_code, capture, started_at, "
            + "duration_ms, input_tokens, output_tokens, cost, price_version, request::text AS request, "
            + "response::text AS response FROM rag_trace WHERE trace_id = ?";
    static final String STEPS_SQL = "SELECT step_index, name, started_offset_ms, duration_ms, detail::text AS detail "
            + "FROM rag_trace_step WHERE trace_id = ? ORDER BY step_index";
    static final String LIST_SQL = "SELECT trace_id, endpoint, status, error_code, started_at, duration_ms "
            + "FROM rag_trace WHERE subject = ? AND (?::timestamptz IS NULL OR started_at < ?::timestamptz) "
            + "ORDER BY started_at DESC, trace_id LIMIT ?";
    static final String PURGE_SQL = "SELECT rag_purge_traces(CAST(? AS interval))";

    private final JdbcTemplate jdbc;

    public TraceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The trace row as column → value (JSON columns as text), or null. */
    public Map<String, Object> find(String traceId) {
        List<Map<String, Object>> rows = jdbc.queryForList(TRACE_SQL, traceId);
        return rows.isEmpty() ? null : new LinkedHashMap<>(rows.get(0));
    }

    public List<Map<String, Object>> steps(String traceId) {
        return jdbc.queryForList(STEPS_SQL, traceId);
    }

    /** The subject's traces, newest first, started before {@code before} (ISO instant) when given. */
    public List<Map<String, Object>> list(String subject, String before, int limit) {
        return jdbc.queryForList(LIST_SQL, subject, before, before, limit);
    }

    /** Deletes traces older than the retention (never younger than one hour); returns how many. */
    public int purge(java.time.Duration retention) {
        Integer deleted = jdbc.queryForObject(PURGE_SQL, Integer.class, retention.toSeconds() + " seconds");
        return deleted == null ? 0 : deleted;
    }
}
