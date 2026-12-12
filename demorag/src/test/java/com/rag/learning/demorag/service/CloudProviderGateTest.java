package com.rag.learning.demorag.service;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.config.ProviderProperties;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Explicit cloud-usage authorization (M1.4, FR-MDL-013, AC-FR-MDL-013) and the provider budget control at the
 * provider gateway, the single path of every query-path provider call: disabled by default with zero
 * attempted calls, an AUDIT entry when enabled, and a daily provider budget that resets at 00:00 UTC.
 */
class CloudProviderGateTest {

    final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-11T23:59:58Z"));
    final Clock clock = new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    };

    @Test
    void cloudProviderCallsAreDisabledByDefaultAndNeverAttempted() {
        ProviderProperties defaults = new ProviderProperties();
        assertThat(defaults.isCloudEnabled()).isFalse();
        ProviderGateway gateway = new ProviderGateway(defaults, clock);
        AtomicInteger attempts = new AtomicInteger();
        try {
            assertThatThrownBy(() -> gateway.call("query embedding", Duration.ofSeconds(1), attempts::incrementAndGet))
                    .isInstanceOfSatisfying(RagPipelineException.class,
                            e -> assertThat(e.code()).isEqualTo(RagErrorCode.PROVIDER_DISABLED));
            assertThat(attempts.get()).isZero();
            assertThat(gateway.circuitOpen()).as("a refusal is not a provider failure").isFalse();
        } finally {
            gateway.destroy();
        }
    }

    @Test
    void enablingCloudCallsWritesAnAuditEntryAndDisabledStartupSaysSo() {
        Logger logger = (Logger) LoggerFactory.getLogger(ProviderGateway.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            ProviderProperties enabled = new ProviderProperties();
            enabled.setCloudEnabled(true);
            new ProviderGateway(enabled).destroy();
            new ProviderGateway(new ProviderProperties()).destroy();
        } finally {
            logger.detachAppender(appender);
        }
        assertThat(appender.list).extracting(ILoggingEvent::getFormattedMessage)
                .anySatisfy(m -> assertThat(m).startsWith("AUDIT cloud-provider-usage ENABLED by configuration")
                        .contains("rag.provider.cloud-enabled=true"))
                .anySatisfy(m -> assertThat(m).startsWith("Cloud provider calls are disabled"));
    }

    @Test
    void theDailyProviderBudgetRefusesFurtherCallsUntilMidnightUtc() throws Exception {
        ProviderProperties p = new ProviderProperties();
        p.setCloudEnabled(true);
        p.setDailyCallBudget(2);
        ProviderGateway gateway = new ProviderGateway(p, clock);
        AtomicInteger attempts = new AtomicInteger();
        try {
            gateway.call("generation", Duration.ofSeconds(5), attempts::incrementAndGet);
            gateway.call("generation", Duration.ofSeconds(5), attempts::incrementAndGet);
            assertThatThrownBy(() -> gateway.call("generation", Duration.ofSeconds(5), attempts::incrementAndGet))
                    .isInstanceOfSatisfying(RagPipelineException.class,
                            e -> assertThat(e.code()).isEqualTo(RagErrorCode.PROVIDER_BUDGET_EXHAUSTED));
            assertThat(attempts.get()).isEqualTo(2);
            now.set(Instant.parse("2026-12-12T00:00:01Z"));
            gateway.call("generation", Duration.ofSeconds(5), attempts::incrementAndGet);
            assertThat(attempts.get()).isEqualTo(3);
        } finally {
            gateway.destroy();
        }
    }

    /** REV-G1-04: a clock stepping back across 00:00 UTC does not open a fresh provider budget. */
    @Test
    void aClockSteppingBackDoesNotResetTheProviderBudget() throws Exception {
        now.set(Instant.parse("2026-12-12T00:00:01Z"));
        ProviderProperties p = new ProviderProperties();
        p.setCloudEnabled(true);
        p.setDailyCallBudget(1);
        ProviderGateway gateway = new ProviderGateway(p, clock);
        AtomicInteger attempts = new AtomicInteger();
        try {
            gateway.call("generation", Duration.ofSeconds(5), attempts::incrementAndGet);
            now.set(Instant.parse("2026-12-11T23:59:59Z"));
            assertThatThrownBy(() -> gateway.call("generation", Duration.ofSeconds(5), attempts::incrementAndGet))
                    .isInstanceOfSatisfying(RagPipelineException.class,
                            e -> assertThat(e.code()).isEqualTo(RagErrorCode.PROVIDER_BUDGET_EXHAUSTED));
            assertThat(attempts.get()).isEqualTo(1);
        } finally {
            gateway.destroy();
        }
    }

    /** REV-G1-04: concurrent callers never get more provider calls than the budget admits. */
    @Test
    void concurrentProviderCallsNeverExceedTheBudget() throws Exception {
        ProviderProperties p = new ProviderProperties();
        p.setCloudEnabled(true);
        p.setDailyCallBudget(40);
        p.setMaxConcurrentCalls(1000);
        now.set(Instant.parse("2026-12-11T12:00:00Z"));
        ProviderGateway gateway = new ProviderGateway(p, clock);
        AtomicInteger attempts = new AtomicInteger();
        AtomicInteger exhausted = new AtomicInteger();
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(16)) {
            java.util.List<java.util.concurrent.Future<?>> futures = new java.util.ArrayList<>();
            for (int t = 0; t < 16; t++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    for (int i = 0; i < 10; i++) {
                        try {
                            gateway.call("generation", Duration.ofSeconds(5), attempts::incrementAndGet);
                        } catch (RagPipelineException e) {
                            assertThat(e.code()).isEqualTo(RagErrorCode.PROVIDER_BUDGET_EXHAUSTED);
                            exhausted.incrementAndGet();
                        }
                    }
                    return null;
                }));
            }
            start.countDown();
            for (var f : futures) {
                f.get();
            }
        } finally {
            gateway.destroy();
        }
        assertThat(attempts.get()).isEqualTo(40);
        assertThat(exhausted.get()).isEqualTo(160 - 40);
    }
}
