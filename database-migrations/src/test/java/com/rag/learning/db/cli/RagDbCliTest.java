package com.rag.learning.db.cli;

import com.rag.learning.db.conformance.SchemaConformanceChecker;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * M1.1-B: the command line has no implicit target, never takes a password argument, and the Flyway
 * configuration is the safe one (no clean, no baseline-on-migrate, session-level lock). Pure unit
 * test: no database is contacted.
 */
class RagDbCliTest {

    private static String run(Map<String, String> env, String... args) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int code = RagDbCli.run(args, env, new PrintStream(buffer, true, StandardCharsets.UTF_8));
        return code + ":" + buffer.toString(StandardCharsets.UTF_8);
    }

    @Test
    void noCommandIsAUsageError() {
        assertThat(run(Map.of())).startsWith(RagDbCli.USAGE + ":");
        assertThat(run(Map.of(), "drop-everything")).startsWith(RagDbCli.USAGE + ":").contains("unknown command");
    }

    @Test
    void thereIsNoDefaultTargetDatabase() {
        assertThat(run(Map.of("RAG_DB_PASSWORD", "x"), "migrate", "--expected-database", "rag_studio"))
                .startsWith(RagDbCli.USAGE + ":").contains("--url or RAG_DB_URL is required");
    }

    @Test
    void passwordComesOnlyFromTheEnvironment() {
        assertThat(run(Map.of("RAG_DB_URL", "jdbc:postgresql://127.0.0.1:1/x"), "info"))
                .startsWith(RagDbCli.USAGE + ":").contains("RAG_DB_PASSWORD must be set");
    }

    @Test
    void recoverRequiresTheExactIndexNameBeforeConnecting() {
        assertThat(run(Map.of("RAG_DB_URL", "jdbc:postgresql://127.0.0.1:1/x", "RAG_DB_PASSWORD", "x"),
                "recover-v2", "--expected-database", "x", "--confirm-drop-invalid-index", "some_other_index"))
                .startsWith(RagDbCli.USAGE + ":");
    }

    @Test
    void flywayConfigurationIsTheSafeOne() {
        Flyway flyway = RagFlyway.load("jdbc:postgresql://127.0.0.1:1/never_connected", "rag_migrator", "unused");
        var config = flyway.getConfiguration();
        assertThat(config.isCleanDisabled()).isTrue();
        assertThat(config.isBaselineOnMigrate()).isFalse();
        assertThat(config.isValidateOnMigrate()).isTrue();
        assertThat(config.isOutOfOrder()).isFalse();
        assertThat(config.isMixed()).isFalse();
        assertThat(config.isPlaceholderReplacement()).isFalse();
        assertThat(config.getInitSql()).isEqualTo("SET ROLE rag_schema_owner");
        assertThat(config.getLocations()).extracting(Object::toString).containsExactly("classpath:db/rag-migrations");
        assertThat(config.getTable()).isEqualTo("flyway_schema_history");
        assertThat(RagFlyway.transactionalLock(flyway)).isFalse();
    }

    @Test
    void versionComparison() {
        assertThat(SchemaConformanceChecker.atLeast("1.0.0", new int[]{0, 8, 0})).isTrue();
        assertThat(SchemaConformanceChecker.atLeast("0.8.0", new int[]{0, 8, 0})).isTrue();
        assertThat(SchemaConformanceChecker.atLeast("0.7.4", new int[]{0, 8, 0})).isFalse();
        assertThat(SchemaConformanceChecker.atLeast("0.5.1", new int[]{0, 8, 0})).isFalse();
        assertThat(SchemaConformanceChecker.atLeast("0.8.0-dev", new int[]{0, 8, 0})).isFalse();
    }
}
