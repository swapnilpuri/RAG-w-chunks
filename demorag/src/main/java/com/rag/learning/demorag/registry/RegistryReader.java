package com.rag.learning.demorag.registry;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Read access to {@code rag_config_version} for the read-only registry list (WF-023, FR-MDL-008..011; ADR-0005).
 * The query service's role has SELECT on the table (V4). Rows are immutable, so no snapshot is needed.
 */
@Component
public class RegistryReader {

    static final String LIST_SQL = "SELECT id, kind, name, body, body_sha256, created_at FROM rag_config_version "
            + "WHERE (?::varchar IS NULL OR kind = ?) ORDER BY kind, name, created_at DESC, id LIMIT ?";

    private final JdbcTemplate jdbc;

    public RegistryReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Registered versions, optionally of one kind, ordered by kind, name and newest first. */
    public List<Map<String, Object>> list(String kind, int limit) {
        return jdbc.queryForList(LIST_SQL, kind, kind, limit);
    }
}
