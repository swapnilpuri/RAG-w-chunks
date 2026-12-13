package com.rag.learning.demorag.it;

import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.usage.BudgetGuard;
import com.rag.learning.demorag.usage.BudgetGuardAccess;
import com.rag.learning.demorag.usage.UsageProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * ADR-0009 (FR-MDL-014, NFR-COST-001, DR-BUDGET-01) against a disposable, migrated PostgreSQL 17 database
 * written by rag_reader: budgets are enforced from the append-only ledger before any call, hold under
 * concurrency across two guard instances (two service instances sharing the database), reset per UTC day,
 * fail closed for unpriced models, and adjustments are appended, never updates. No provider is called.
 */
class UsageBudgetIT {

    static final String ALICE = "apikey:key-0000000a";
    static final String BOB = "apikey:key-0000000b";
    static final String MODEL = "synthetic-chat";
    static final Instant DAY_ONE = Instant.parse("2026-12-12T10:00:00Z");

    private static String database;

    @BeforeAll
    static void migrate() throws Exception {
        DisposablePostgres.require(Server.PG17);
        database = DisposablePostgres.freshMigratedDatabase("usage_budget");
    }

    @AfterAll
    static void drop() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    static void clearLedger() throws SQLException {
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement()) {
            s.execute("TRUNCATE rag_usage_ledger");
        }
    }

    static UsageProperties properties(long subjectTokens, String subjectCost, String globalCost) {
        UsageProperties p = new UsageProperties();
        p.getBudget().setPerRequestTokens(5_000);
        p.getBudget().setSubjectDailyTokens(subjectTokens);
        p.getBudget().setSubjectDailyCost(new BigDecimal(subjectCost));
        p.getBudget().setGlobalDailyCost(new BigDecimal(globalCost));
        p.getPricing().setModels(List.of(MODEL + ":1.00:2.00", "free-embedding:0:0"));
        return p;
    }

    static BudgetGuard guard(UsageProperties properties, AtomicReference<Instant> now) {
        DriverManagerDataSource ds = new DriverManagerDataSource(DisposablePostgres.url(Server.PG17, database),
                SchemaContract.ROLE_READER, DisposablePostgres.rolePassword(SchemaContract.ROLE_READER));
        Clock clock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now.get();
            }
        };
        return BudgetGuardAccess.create(new JdbcTemplate(ds), new DataSourceTransactionManager(ds), properties,
                new SimpleMeterRegistry(), clock, MODEL, "free-embedding");
    }

    static String one(String sql) throws SQLException {
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement();
             var rs = s.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    @Test
    void theSubjectTokenBudgetHoldsAcrossCallsAndOtherSubjectsAreUnaffected() throws Exception {
        clearLedger();
        AtomicReference<Instant> now = new AtomicReference<>(DAY_ONE);
        BudgetGuard guard = guard(properties(3_000, "100", "100"), now);
        guard.reserveGeneration(ALICE, null, 1_000, 0);
        guard.reserveGeneration(ALICE, null, 1_500, 500);
        assertThatThrownBy(() -> guard.reserveGeneration(ALICE, null, 1, 0))
                .isInstanceOf(RagPipelineException.class)
                .extracting(e -> ((RagPipelineException) e).code()).isEqualTo(RagErrorCode.BUDGET_EXCEEDED);
        guard.reserveGeneration(BOB, null, 2_000, 0);
        assertThat(one("SELECT sum(input_tokens + output_tokens) FROM rag_usage_ledger WHERE subject = '" + ALICE + "'"))
                .isEqualTo("3000");
        assertThat(one("SELECT count(*) FROM rag_usage_ledger")).as("a refusal writes nothing").isEqualTo("3");
        // The next UTC day starts empty.
        now.set(DAY_ONE.plusSeconds(86_400));
        guard.reserveGeneration(ALICE, null, 3_000, 0);
    }

    @Test
    void perRequestSubjectCostAndGlobalCostBudgetsRefuseBeforeTheCall() throws Exception {
        clearLedger();
        AtomicReference<Instant> now = new AtomicReference<>(DAY_ONE);
        // 1.00 per 1k input, 2.00 per 1k output.
        BudgetGuard guard = guard(properties(1_000_000, "3.00", "4.00"), now);
        assertThatThrownBy(() -> guard.reserveGeneration(ALICE, null, 4_000, 1_001))
                .as("per-request tokens").extracting(e -> ((RagPipelineException) e).code())
                .isEqualTo(RagErrorCode.BUDGET_EXCEEDED);
        guard.reserveGeneration(ALICE, null, 1_000, 1_000); // 3.00
        assertThatThrownBy(() -> guard.reserveGeneration(ALICE, null, 10, 0)).as("subject cost")
                .extracting(e -> ((RagPipelineException) e).code()).isEqualTo(RagErrorCode.BUDGET_EXCEEDED);
        guard.reserveGeneration(BOB, null, 1_000, 0); // global 4.00
        assertThatThrownBy(() -> guard.reserveGeneration(BOB, null, 10, 0)).as("global cost")
                .extracting(e -> ((RagPipelineException) e).code()).isEqualTo(RagErrorCode.BUDGET_EXCEEDED);
        assertThat(one("SELECT sum(cost) FROM rag_usage_ledger")).isEqualTo("4.000000");
    }

    @Test
    void anUnpricedModelIsRefusedBeforeAnyCallAndNothingIsWritten() throws Exception {
        clearLedger();
        UsageProperties p = properties(1_000_000, "100", "100");
        p.getPricing().setModels(List.of("free-embedding:0:0"));
        BudgetGuard guard = guard(p, new AtomicReference<>(DAY_ONE));
        assertThatThrownBy(() -> guard.reserveGeneration(ALICE, null, 10, 10))
                .extracting(e -> ((RagPipelineException) e).code()).isEqualTo(RagErrorCode.INVALID_CONFIGURATION);
        assertThat(one("SELECT count(*) FROM rag_usage_ledger")).isEqualTo("0");
    }

    @Test
    void concurrentReservationsFromTwoInstancesNeverExceedTheBudget() throws Exception {
        clearLedger();
        AtomicReference<Instant> now = new AtomicReference<>(DAY_ONE);
        UsageProperties p = properties(10_000, "1000", "1000");
        List<BudgetGuard> instances = List.of(guard(p, now), guard(p, now));
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                BudgetGuard g = instances.get(i % 2);
                Callable<Boolean> attempt = () -> {
                    try {
                        g.reserveGeneration(ALICE, null, 700, 0);
                        return true;
                    } catch (RagPipelineException e) {
                        assertThat(e.code()).isEqualTo(RagErrorCode.BUDGET_EXCEEDED);
                        return false;
                    }
                };
                results.add(pool.submit(attempt));
            }
            int admitted = 0;
            for (Future<Boolean> r : results) {
                admitted += r.get() ? 1 : 0;
            }
            assertThat(admitted).as("floor(10000 / 700) reservations fit").isEqualTo(14);
        } finally {
            pool.shutdownNow();
        }
        assertThat(Long.parseLong(one("SELECT sum(input_tokens + output_tokens) FROM rag_usage_ledger")))
                .isLessThanOrEqualTo(10_000L).isEqualTo(9_800L);
    }

    @Test
    void settlementAppendsTheDifferenceAndTheLedgerIsAppendOnlyAndRegistered() throws Exception {
        clearLedger();
        AtomicReference<Instant> now = new AtomicReference<>(DAY_ONE);
        BudgetGuard guard = guard(properties(5_000, "100", "100"), now);
        BudgetGuard.Reservation r = guard.reserveGeneration(ALICE, "a".repeat(32), 2_000, 2_000);
        guard.settle(r, 1_200, 300);
        assertThat(one("SELECT string_agg(entry || ':' || input_tokens || ':' || output_tokens || ':' || cost, ',' "
                + "ORDER BY created_at, entry DESC) FROM rag_usage_ledger"))
                .isEqualTo("RESERVED:2000:2000:6.000000,ADJUSTMENT:-800:-1700:-4.200000");
        // The adjustment freed budget: 5000 - 1500 = 3500 tokens left today.
        guard.reserveGeneration(ALICE, null, 3_500, 0);
        guard.settle(r, null, null); // unknown usage keeps the reservation: nothing appended
        assertThat(one("SELECT count(*) FROM rag_usage_ledger")).isEqualTo("3");
        assertThat(one("SELECT count(DISTINCT price_version) || ':' || count(DISTINCT model_config_id) FROM rag_usage_ledger"))
                .isEqualTo("1:1");
        assertThat(one("SELECT count(*) FROM rag_config_version r JOIN (SELECT DISTINCT price_version AS id FROM rag_usage_ledger "
                + "UNION SELECT DISTINCT model_config_id FROM rag_usage_ledger) u ON u.id = r.id"))
                .as("the price table and model are registered versions").isEqualTo("2");
        try (Connection c = DisposablePostgres.connect(database, SchemaContract.ROLE_READER); Statement s = c.createStatement()) {
            assertThatThrownBy(() -> s.execute("UPDATE rag_usage_ledger SET cost = 0"))
                    .isInstanceOf(SQLException.class).extracting(e -> ((SQLException) e).getSQLState()).isEqualTo("42501");
            assertThatThrownBy(() -> s.execute("DELETE FROM rag_usage_ledger"))
                    .isInstanceOf(SQLException.class).extracting(e -> ((SQLException) e).getSQLState()).isEqualTo("42501");
        }
    }
}
