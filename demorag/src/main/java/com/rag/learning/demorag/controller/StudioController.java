package com.rag.learning.demorag.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rag.learning.demorag.access.AccessDirectory;
import com.rag.learning.demorag.access.PrincipalResolver;
import com.rag.learning.demorag.access.Role;
import com.rag.learning.demorag.access.Subjects;
import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.registry.RegistryReader;
import com.rag.learning.demorag.strategy.StrategyRegistry;
import com.rag.learning.demorag.studio.ObservabilitySummary;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataAccessException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Read-only catalogue for the Studio shell (ADR-0010): the registered strategies (WF-012, WF-014 strategy
 * selector), the knowledge bases the caller may read (the scope selector), the registered configuration versions
 * (WF-023, read-only in M3.1) and the in-app observability summary (WF-026, ADMIN only; ADR-0006 §5). Nothing
 * here changes state, and nothing exposes another principal's data: the knowledge-base list is the caller's own
 * readable set, the same one retrieval is scoped to (ADR-0007).
 */
@RestController
@RequestMapping("/api/rag/v1")
public class StudioController {

    static final int MAX_REGISTRY_LIMIT = 500;
    static final Set<String> KINDS = Set.of("EMBEDDING", "MODEL", "PROMPT", "STRATEGY", "PRICE");

    private final StrategyRegistry strategies;
    private final AccessDirectory directory;
    private final RegistryReader registry;
    private final ObservabilitySummary summary;
    private final PrincipalResolver principals;
    private final ObjectMapper json = new ObjectMapper();

    public StudioController(StrategyRegistry strategies, AccessDirectory directory, RegistryReader registry,
                            ObservabilitySummary summary, PrincipalResolver principals) {
        this.strategies = strategies;
        this.directory = directory;
        this.registry = registry;
        this.summary = summary;
        this.principals = principals;
    }

    /** The registered strategies in registration order, with their exact version ids. */
    @GetMapping("/strategies")
    public Map<String, Object> strategies() {
        List<Map<String, Object>> items = new ArrayList<>();
        for (StrategyRegistry.Entry e : strategies.entries()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", e.name());
            item.put("configId", e.configId());
            item.put("legacyId", e.strategy().legacyId());
            item.put("service", e.strategy().service());
            item.put("type", e.strategy().type());
            item.put("parameters", e.strategy().parameters() == null ? Map.of() : e.strategy().parameters());
            item.put("embeddingProfileId", e.embeddingProfileId());
            items.add(item);
        }
        return Map.of("items", items);
    }

    /** The knowledge bases the caller may read: the default scope of its questions. */
    @GetMapping("/knowledge-bases")
    public Map<String, Object> knowledgeBases(HttpServletRequest request) {
        String subject = Subjects.of(request);
        String effective = Subjects.isValid(subject) ? subject : Subjects.ANONYMOUS;
        try {
            List<Map<String, Object>> items = new ArrayList<>();
            for (String id : directory.readableKnowledgeBases(effective)) {
                items.add(Map.of("id", id));
            }
            return Map.of("items", items);
        } catch (DataAccessException e) {
            throw new RagPipelineException(RagErrorCode.DATABASE_UNAVAILABLE, "The database is unavailable.", e);
        }
    }

    /** Registered configuration versions (immutable, content-addressed), optionally of one kind. */
    @GetMapping("/registry")
    public Map<String, Object> registry(@RequestParam(value = "kind", required = false) String kind,
                                        @RequestParam(value = "limit", defaultValue = "100") int limit) {
        if (kind != null && !KINDS.contains(kind)) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST,
                    "kind must be one of " + String.join(", ", KINDS.stream().sorted().toList()) + ".");
        }
        if (limit < 1 || limit > MAX_REGISTRY_LIMIT) {
            throw new RagPipelineException(RagErrorCode.INVALID_REQUEST,
                    "limit must be between 1 and " + MAX_REGISTRY_LIMIT + ".");
        }
        try {
            List<Map<String, Object>> items = new ArrayList<>();
            for (Map<String, Object> row : registry.list(kind, limit)) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", row.get("id"));
                item.put("kind", row.get("kind"));
                item.put("name", row.get("name"));
                item.put("bodySha256", row.get("body_sha256"));
                Object created = row.get("created_at");
                item.put("createdAt", created instanceof java.sql.Timestamp ts ? ts.toInstant().toString()
                        : created == null ? null : created.toString());
                item.put("body", parse(row.get("body")));
                items.add(item);
            }
            return Map.of("items", items);
        } catch (DataAccessException e) {
            throw new RagPipelineException(RagErrorCode.DATABASE_UNAVAILABLE, "The database is unavailable.", e);
        }
    }

    /** The in-app observability summary; ADMIN only (costs and error rates are operational data). */
    @GetMapping("/observability/summary")
    public Map<String, Object> observability(HttpServletRequest request) {
        boolean admin;
        try {
            admin = principals.resolve(Subjects.of(request)).has(Role.ADMIN);
        } catch (DataAccessException e) {
            throw new RagPipelineException(RagErrorCode.DATABASE_UNAVAILABLE, "The database is unavailable.", e);
        }
        if (!admin) {
            throw new RagPipelineException(RagErrorCode.FORBIDDEN, "The observability summary requires the ADMIN role.");
        }
        return summary.summary();
    }

    private Object parse(Object text) {
        if (text == null) {
            return null;
        }
        try {
            return json.readValue(text.toString(), Object.class);
        } catch (Exception e) {
            return null;
        }
    }
}
