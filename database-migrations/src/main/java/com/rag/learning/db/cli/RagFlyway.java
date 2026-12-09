package com.rag.learning.db.cli;

import com.rag.learning.db.contract.SchemaContract;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.flywaydb.database.postgresql.PostgreSQLConfigurationExtension;

import java.util.Map;

/**
 * The one Flyway configuration used for every migration operation (M1.1-B, HD-04).
 *
 * <ul>
 *   <li>Connects as the migrator and assumes {@code rag_schema_owner} ({@code initSql SET ROLE}), so
 *       every object, including the history table, is owned by the schema owner.</li>
 *   <li>Migrations only from {@code classpath:db/rag-migrations}; no placeholder processing.</li>
 *   <li>{@code cleanDisabled=true}; {@code baselineOnMigrate=false} (an existing database is adopted
 *       only through the explicit, verified {@code adopt} command); {@code validateOnMigrate=true};
 *       no out-of-order, mixed or grouped migrations.</li>
 *   <li>{@code flyway.postgresql.transactional.lock=false}: Flyway holds a session-level advisory
 *       lock instead of a transaction-level one, so no open transaction of Flyway's own can block
 *       {@code CREATE INDEX CONCURRENTLY} in V2.</li>
 * </ul>
 */
public final class RagFlyway {

    private RagFlyway() {
    }

    public static FluentConfiguration configure(String url, String user, String password) {
        return Flyway.configure(RagFlyway.class.getClassLoader())
                .dataSource(url, user, password)
                .initSql("SET ROLE " + SchemaContract.ROLE_SCHEMA_OWNER)
                .locations("classpath:" + SchemaContract.MIGRATION_LOCATION)
                .schemas(SchemaContract.SCHEMA)
                .defaultSchema(SchemaContract.SCHEMA)
                .createSchemas(false)
                .table(SchemaContract.HISTORY_TABLE)
                .baselineOnMigrate(false)
                .cleanDisabled(true)
                .validateOnMigrate(true)
                .outOfOrder(false)
                .mixed(false)
                .group(false)
                .placeholderReplacement(false)
                .connectRetries(0)
                .lockRetryCount(60)
                .configuration(Map.of("flyway.postgresql.transactional.lock", "false"));
    }

    public static Flyway load(String url, String user, String password) {
        Flyway flyway = configure(url, user, password).load();
        if (transactionalLock(flyway)) {
            throw new IllegalStateException("Flyway transactional advisory lock must be disabled for V2 (CREATE INDEX CONCURRENTLY)");
        }
        return flyway;
    }

    /** Whether Flyway would use transaction-level advisory locks (must be false). */
    public static boolean transactionalLock(Flyway flyway) {
        return flyway.getConfiguration().getPluginRegister()
                .getPlugin(PostgreSQLConfigurationExtension.class).isTransactionalLock();
    }
}
