package com.rag.learning.demorag.it;

import java.util.List;

import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.conformance.RuntimeSchemaVerifier.SchemaNotReadyException;
import com.rag.learning.db.it.DisposablePostgres;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.demorag.DemoragApplication;
import com.rag.learning.demorag.config.DatabaseSchemaReadiness;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * M1.1-B application integration (HD-04) for the retrieval service, against a disposable PostgreSQL 17
 * database migrated by the database-migrations command line (profile db-it; never a developer
 * database). Providers stay Mockito mocks (hermetic configuration).
 *
 * <ul>
 *   <li>Startup verifies the migrated schema with the read-only runtime role and changes no schema
 *       object; the Spring AI vector store never initialises a schema.</li>
 *   <li>Startup fails on an unmigrated database and with a role that can write.</li>
 * </ul>
 */
@HermeticSpringBootTest
class DemoragDatabaseIT {

    private static String database;
    private static List<String> catalogBeforeStartup;

    @DynamicPropertySource
    static void disposableDatabase(DynamicPropertyRegistry registry) throws Exception {
        DisposablePostgres.require(Server.PG17);
        database = DisposablePostgres.freshMigratedDatabase("demorag_app");
        catalogBeforeStartup = DisposablePostgres.catalogSnapshot(Server.PG17, database);
        registry.add("spring.datasource.url", () -> DisposablePostgres.url(Server.PG17, database));
        registry.add("spring.datasource.username", () -> SchemaContract.ROLE_READER);
        registry.add("spring.datasource.password", () -> DisposablePostgres.rolePassword(SchemaContract.ROLE_READER));
        registry.add("rag.database.schema-validation.enabled", () -> "true");
    }

    @AfterAll
    static void dropDatabases() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    @Autowired
    private DatabaseSchemaReadiness readiness;

    @Autowired
    private Environment env;

    @Test
    void startupVerifiedTheMigratedSchemaWithTheReadOnlyRoleAndChangedNoSchemaObject() throws Exception {
        assertThat(readiness.result()).isNotNull();
        assertThat(readiness.result().runtimeRole()).isEqualTo(SchemaContract.ROLE_READER);
        assertThat(readiness.annIndexAvailable()).isTrue();
        assertThat(env.getProperty("spring.ai.vectorstore.pgvector.initialize-schema")).isEqualTo("false");
        assertThat(env.getProperty("spring.flyway.enabled")).isEqualTo("false");
        assertThat(DisposablePostgres.catalogSnapshot(Server.PG17, database)).isEqualTo(catalogBeforeStartup);
    }

    // ------------------------------------------------------------------ startup refusals

    private static Throwable startupFailure(String db, String user, String password) {
        String[] args = {
                "--spring.profiles.active=test",
                "--spring.datasource.url=" + DisposablePostgres.url(Server.PG17, db),
                "--spring.datasource.username=" + user,
                "--spring.datasource.password=" + password,
                "--rag.database.schema-validation.enabled=true",
                "--spring.main.web-application-type=none",
                "--spring.main.allow-bean-definition-overriding=true",
                "--spring.autoconfigure.exclude="
                        + "org.springframework.ai.model.google.genai.autoconfigure.chat.GoogleGenAiChatAutoConfiguration,"
                        + "org.springframework.ai.model.google.genai.autoconfigure.embedding.GoogleGenAiEmbeddingConnectionAutoConfiguration,"
                        + "org.springframework.ai.model.google.genai.autoconfigure.embedding.GoogleGenAiTextEmbeddingAutoConfiguration,"
                        + "org.springframework.ai.vectorstore.pgvector.autoconfigure.PgVectorStoreAutoConfiguration"};
        try (var ignored = new SpringApplicationBuilder(DemoragApplication.class, RefusalStartupMocks.class).run(args)) {
            return null;
        } catch (Throwable t) {
            return t;
        }
    }

    private static SchemaNotReadyException schemaNotReady(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause()) {
            if (t instanceof SchemaNotReadyException e) {
                return e;
            }
        }
        throw new AssertionError("startup did not fail with SchemaNotReadyException", failure);
    }

    @Test
    void startupFailsOnAnUnmigratedDatabaseAndCreatesNothing() throws Exception {
        String db = DisposablePostgres.createDatabase(Server.PG17, "demorag_unmigrated");
        DisposablePostgres.bootstrap(db);
        List<String> before = DisposablePostgres.catalogSnapshot(Server.PG17, db);
        Throwable failure = startupFailure(db, SchemaContract.ROLE_READER,
                DisposablePostgres.rolePassword(SchemaContract.ROLE_READER));
        assertThat(schemaNotReady(failure).report().issueCodes()).contains("TABLE_MISSING", "HISTORY_MISSING");
        assertThat(DisposablePostgres.catalogSnapshot(Server.PG17, db)).isEqualTo(before);
    }

    @Test
    void startupFailsWithARoleThatCanWrite() {
        Throwable failure = startupFailure(database, SchemaContract.ROLE_INGEST,
                DisposablePostgres.rolePassword(SchemaContract.ROLE_INGEST));
        assertThat(schemaNotReady(failure).report().issueCodes()).contains("RUNTIME_ROLE_NOT_LEAST_PRIVILEGE");
    }
}
