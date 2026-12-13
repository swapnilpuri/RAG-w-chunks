package com.rag.learning.demorag.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rag.learning.demorag.access.PrincipalResolver;
import com.rag.learning.demorag.access.RagPrincipal;
import com.rag.learning.demorag.access.Role;
import com.rag.learning.demorag.access.Subjects;
import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.trace.TraceRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataAccessException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Execution traces (WF-015 evidence drawer, WF-025 trace viewer; FR-CHAT-009, FR-OBS-013). A principal reads
 * its own traces; an ADMIN reads any. Another principal's trace and a missing one are the same 404
 * (THREAT_MODEL T-12). Stored traces are already redacted per {@code rag.trace.capture}.
 */
@RestController
@RequestMapping("/api/rag/v1/traces")
public class TraceController {

    static final Pattern TRACE_ID = Pattern.compile("^[0-9a-f]{32}$");
    static final int MAX_LIMIT = 100;

    private final TraceRepository repository;
    private final PrincipalResolver principals;
    private final ObjectMapper json = new ObjectMapper();

    public TraceController(TraceRepository repository, PrincipalResolver principals) {
        this.repository = repository;
        this.principals = principals;
    }

    @GetMapping("/{traceId}")
    public Map<String, Object> trace(@PathVariable String traceId, HttpServletRequest request) {
        if (!TRACE_ID.matcher(traceId).matches()) {
            throw new RagPipelineException(RagErrorCode.NOT_FOUND, "No such trace.");
        }
        try {
            RagPrincipal principal = principals.resolve(Subjects.of(request));
            Map<String, Object> row = repository.find(traceId);
            if (row == null || !(principal.has(Role.ADMIN) || principal.subject().equals(row.get("subject")))) {
                throw new RagPipelineException(RagErrorCode.NOT_FOUND, "No such trace.");
            }
            Map<String, Object> body = new LinkedHashMap<>();
            for (Map.Entry<String, Object> e : row.entrySet()) {
                String key = camel(e.getKey());
                Object value = e.getValue();
                if (key.equals("request") || key.equals("response")) {
                    value = parse(value);
                } else if (value instanceof java.sql.Timestamp ts) {
                    value = ts.toInstant().toString();
                }
                body.put(key, value);
            }
            List<Map<String, Object>> steps = new ArrayList<>();
            for (Map<String, Object> step : repository.steps(traceId)) {
                Map<String, Object> s = new LinkedHashMap<>();
                s.put("index", step.get("step_index"));
                s.put("name", step.get("name"));
                s.put("startedOffsetMs", step.get("started_offset_ms"));
                s.put("durationMs", step.get("duration_ms"));
                s.put("detail", parse(step.get("detail")));
                steps.add(s);
            }
            body.put("steps", steps);
            return body;
        } catch (DataAccessException e) {
            throw new RagPipelineException(RagErrorCode.DATABASE_UNAVAILABLE, "The database is unavailable.", e);
        }
    }

    /** The caller's own traces, newest first; {@code before} (ISO instant) pages backwards. */
    @GetMapping
    public Map<String, Object> list(@RequestParam(value = "limit", defaultValue = "20") int limit,
                                    @RequestParam(value = "before", required = false) String before,
                                    HttpServletRequest request) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "limit must be between 1 and " + MAX_LIMIT + ".");
        }
        if (before != null) {
            try {
                Instant.parse(before);
            } catch (DateTimeParseException e) {
                throw new RagPipelineException(RagErrorCode.INVALID_REQUEST, "before must be an ISO-8601 instant.");
            }
        }
        try {
            List<Map<String, Object>> items = new ArrayList<>();
            String next = null;
            for (Map<String, Object> row : repository.list(Subjects.of(request), before, limit)) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("traceId", row.get("trace_id"));
                item.put("endpoint", row.get("endpoint"));
                item.put("status", row.get("status"));
                item.put("errorCode", row.get("error_code"));
                String started = ((java.sql.Timestamp) row.get("started_at")).toInstant().toString();
                item.put("startedAt", started);
                item.put("durationMs", row.get("duration_ms"));
                items.add(item);
                next = started;
            }
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("items", items);
            body.put("nextCursor", items.size() == limit ? next : null);
            return body;
        } catch (DataAccessException e) {
            throw new RagPipelineException(RagErrorCode.DATABASE_UNAVAILABLE, "The database is unavailable.", e);
        }
    }

    private Object parse(Object text) {
        if (text == null) {
            return null;
        }
        try {
            return json.readValue(text.toString(), Object.class); // plain maps and lists, serialised by the web layer
        } catch (Exception e) {
            return null;
        }
    }

    static String camel(String column) {
        StringBuilder sb = new StringBuilder();
        boolean upper = false;
        for (char c : column.toCharArray()) {
            if (c == '_') {
                upper = true;
            } else {
                sb.append(upper ? Character.toUpperCase(c) : c);
                upper = false;
            }
        }
        return sb.toString();
    }
}
