package com.rag.learning.demorag.it;

import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.Connection;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * AC-M3.1-05: the readiness probe reports DOWN within 10 s of a database outage, and UP again after it. The
 * outage is simulated on a disposable, migrated PostgreSQL 17 database only: new connections are refused
 * ({@code ALLOW_CONNECTIONS false}) and the service's open connections are terminated, which is what a
 * restarted or unreachable server looks like to the pool. The liveness probe stays UP (an outage must not
 * get the process restarted).
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
class HealthOutageIT {

    static final long DOWN_WITHIN_MILLIS = 10_000;

    private static String database;

    @DynamicPropertySource
    static void disposableDatabase(DynamicPropertyRegistry registry) throws Exception {
        DisposablePostgres.require(Server.PG17);
        database = DisposablePostgres.freshMigratedDatabase("health_outage");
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
    private MockMvc mvc;

    private int status(String probe) throws Exception {
        return mvc.perform(get("/actuator/health/" + probe)).andReturn().getResponse().getStatus();
    }

    private static void allowConnections(boolean allow) throws Exception {
        try (Connection c = DisposablePostgres.admin(Server.PG17, DisposablePostgres.adminDatabase(Server.PG17)); Statement s = c.createStatement()) {
            s.execute("ALTER DATABASE \"" + database + "\" ALLOW_CONNECTIONS " + allow);
            if (!allow) {
                s.execute("SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '" + database + "'");
            }
        }
    }

    /** Milliseconds until the probe answers {@code expected}, or -1 after {@code limitMillis}. */
    private long millisUntil(String probe, int expected, long limitMillis) throws Exception {
        long start = System.nanoTime();
        while ((System.nanoTime() - start) / 1_000_000 < limitMillis) {
            if (status(probe) == expected) {
                return (System.nanoTime() - start) / 1_000_000;
            }
            Thread.sleep(200);
        }
        return -1;
    }

    @Test
    void readinessIsDownWithinTenSecondsOfADatabaseOutageAndUpAfterIt() throws Exception {
        assertThat(status("readiness")).isEqualTo(200);
        assertThat(status("liveness")).isEqualTo(200);
        long down;
        try {
            allowConnections(false);
            down = millisUntil("readiness", 503, 30_000);
            assertThat(status("liveness")).as("an outage must not fail liveness").isEqualTo(200);
        } finally {
            allowConnections(true);
        }
        System.out.println("HEALTH readiness_down_ms=" + down);
        assertThat(down).as("readiness DOWN after the outage (ms)").isBetween(0L, DOWN_WITHIN_MILLIS);
        assertThat(millisUntil("readiness", 200, 30_000)).as("readiness UP again after the outage").isNotNegative();
    }
}
