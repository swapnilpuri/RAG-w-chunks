package com.rag.learning.demorag.support;

import com.rag.learning.demorag.audit.AuditEvent;
import com.rag.learning.demorag.audit.AuditLog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** The in-memory audit log of database-free test contexts ({@link HermeticPersistenceOverride}). */
public final class RecordingAuditLog implements AuditLog {

    private final List<AuditEvent> events = new CopyOnWriteArrayList<>();

    @Override
    public void record(AuditEvent event) {
        events.add(event);
    }

    public List<AuditEvent> events() {
        return List.copyOf(events);
    }

    @Override
    public List<Map<String, Object>> list(int limit, String before) {
        List<Map<String, Object>> rows = new ArrayList<>();
        List<AuditEvent> all = new ArrayList<>(events);
        java.util.Collections.reverse(all);
        for (AuditEvent e : all.subList(0, Math.min(limit, all.size()))) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("subject", e.subject());
            row.put("action", e.action());
            row.put("target", e.target());
            row.put("outcome", e.outcome().name());
            row.put("correlation_id", e.correlationId());
            row.put("trace_id", e.traceId());
            rows.add(row);
        }
        return rows;
    }
}
