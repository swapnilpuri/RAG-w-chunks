package com.rag.learning.demorag.config;

import java.sql.Connection;
import java.sql.SQLException;

import javax.sql.DataSource;

import com.rag.learning.db.conformance.RuntimeSchemaVerifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Startup schema readiness (M1.1-B HD-04, M1.1-C DEF-004).
 *
 * <p>The service never creates, alters or migrates the schema. Before it starts, it verifies read-only,
 * through {@link RuntimeSchemaVerifier}, that the database is a managed database migrated to this build's
 * latest schema version (catalog conformance, migration history, stored embedding dimension 3072) and
 * that it connects with a least-privilege runtime role (READ_ONLY access). Any mismatch fails startup
 * with a classified report; there is no automatic repair and no fallback to another database.
 *
 * <p>A missing or invalid ANN index is the only tolerated deviation: it is reported by
 * {@link #annIndexAvailable()} and retrieval then uses its exact path (M1.1-C).
 */
@Component
@ConditionalOnProperty(name = "rag.database.schema-validation.enabled", havingValue = "true", matchIfMissing = true)
public class DatabaseSchemaReadiness implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(DatabaseSchemaReadiness.class);

    private final DataSource dataSource;
    private volatile RuntimeSchemaVerifier.Result result;

    public DatabaseSchemaReadiness(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void afterPropertiesSet() {
        try (Connection connection = dataSource.getConnection()) {
            result = RuntimeSchemaVerifier.verify(connection, RuntimeSchemaVerifier.Access.READ_ONLY);
        } catch (SQLException e) {
            throw new IllegalStateException("The database schema readiness check could not run ("
                    + e.getSQLState() + "): " + e.getMessage(), e);
        }
        log.info("Database schema ready: database={}, migration history={}, runtime role={}, ANN index available={}",
                result.report().facts().get("database"), result.report().facts().get("history_versions"),
                result.runtimeRole(), result.annIndexAvailable());
        if (!result.annIndexAvailable()) {
            log.warn("The ANN index is missing or not valid; retrieval uses the exact search path until it is "
                    + "rebuilt (see docs/database/RECOVERY_RUNBOOK.md)");
        }
    }

    public RuntimeSchemaVerifier.Result result() {
        return result;
    }

    public boolean annIndexAvailable() {
        return result != null && result.annIndexAvailable();
    }
}
