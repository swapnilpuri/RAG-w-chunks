package com.rag.learning.demorag.usage;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;

/** Test access to the clock-injecting constructor of {@link BudgetGuard}. */
public final class BudgetGuardAccess {

    private BudgetGuardAccess() {
    }

    public static BudgetGuard create(JdbcTemplate jdbc, PlatformTransactionManager transactionManager,
                                     UsageProperties properties, MeterRegistry meters, Clock clock, String chatModel,
                                     String embeddingModel) {
        return new BudgetGuard(jdbc, transactionManager, properties, meters, clock, chatModel, embeddingModel);
    }
}
