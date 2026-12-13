package com.rag.learning.demorag.registry;

import com.rag.learning.core.registry.ContentAddressedId;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registers the query service's effective configuration versions in {@code rag_config_version} (ADR-0005 §3):
 * idempotently ({@code ON CONFLICT DO NOTHING}), in declaration order (so a strategy's embedding profile comes
 * before the strategy), and never on the request path. Registration runs before the first execution trace is
 * written, and is retried before later traces while the database is unavailable; it never fails a request.
 */
@Component
@Slf4j
public class ConfigurationRegistrar {

    static final String REGISTER_SQL = "INSERT INTO rag_config_version (id, kind, name, body, body_sha256, content_key) "
            + "VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (id) DO NOTHING";

    private final JdbcTemplate jdbc;
    private final Map<String, ContentAddressedId> pending = new LinkedHashMap<>();

    public ConfigurationRegistrar(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Declares a version to register (once). */
    public synchronized void declare(ContentAddressedId version) {
        pending.putIfAbsent(version.id(), version);
    }

    /** Whether every declared version is registered. */
    public synchronized boolean complete() {
        return pending.isEmpty();
    }

    /**
     * Registers the declared versions that are not registered yet. Returns true when none is left; a database
     * failure is logged without content and leaves the rest pending.
     */
    public boolean registerPending() {
        List<ContentAddressedId> todo;
        synchronized (this) {
            if (pending.isEmpty()) {
                return true;
            }
            todo = new ArrayList<>(pending.values());
        }
        for (ContentAddressedId v : todo) {
            try {
                jdbc.update(REGISTER_SQL, v.id(), v.kind().name(), v.name(), v.canonicalBody(), v.bodySha256(),
                        v.contentKey());
            } catch (DataAccessException e) {
                log.warn("Configuration {} not registered yet ({}); retried before the next trace", v.id(),
                        e.getClass().getSimpleName());
                return false;
            }
            synchronized (this) {
                pending.remove(v.id());
            }
        }
        return true;
    }
}
