package com.rag.learning.demorag.trace;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** ADR-0006 §3, THREAT_MODEL T-15: tracing never blocks or fails a request. */
class TraceWriterTest {

    static PlatformTransactionManager tm() {
        PlatformTransactionManager tm = mock(PlatformTransactionManager.class);
        when(tm.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        return tm;
    }

    @Test
    void aFullQueueDropsAndCountsInsteadOfBlocking() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.update(anyString(), any(Object[].class))).thenAnswer(inv -> {
            release.await(5, TimeUnit.SECONDS);
            return 1;
        });
        TraceProperties properties = new TraceProperties();
        properties.setQueueCapacity(1);
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        TraceWriter writer = new TraceWriter(jdbc, tm(), properties, meters);
        try {
            long start = System.nanoTime();
            int accepted = 0;
            for (int i = 0; i < 20; i++) {
                accepted += writer.submit(TraceRedactionTest.trace()) ? 1 : 0;
            }
            assertThat((System.nanoTime() - start) / 1_000_000).as("never blocks").isLessThan(1000);
            assertThat(accepted).isBetween(1, 2);
            assertThat(meters.counter("rag.trace.dropped").count()).isEqualTo(20 - accepted);
        } finally {
            release.countDown();
            writer.destroy();
        }
    }

    @Test
    void aDatabaseFailureIsCountedNotThrown() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.update(anyString(), any(Object[].class))).thenThrow(new org.springframework.dao.DataAccessResourceFailureException("down"));
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        TraceWriter writer = new TraceWriter(jdbc, tm(), new TraceProperties(), meters);
        writer.write(TraceRedactionTest.trace());
        assertThat(meters.counter("rag.trace.failed").count()).isEqualTo(1);
        writer.destroy();
    }

    @Test
    void disabledTracingSubmitsNothingAndSamplingFollowsTheRate() throws Exception {
        TraceProperties properties = new TraceProperties();
        properties.setEnabled(false);
        TraceWriter writer = new TraceWriter(mock(JdbcTemplate.class), tm(), properties, new SimpleMeterRegistry());
        assertThat(writer.submit(TraceRedactionTest.trace())).isFalse();
        assertThat(writer.sampled()).isFalse();
        properties.setEnabled(true);
        properties.setSampleRate(0.0);
        assertThat(writer.sampled()).isFalse();
        properties.setSampleRate(1.0);
        assertThat(writer.sampled()).isTrue();
        writer.destroy();
    }
}
