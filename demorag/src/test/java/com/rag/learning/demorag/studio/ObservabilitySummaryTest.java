package com.rag.learning.demorag.studio;

import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The WF-026 summary reads only {@code rag.*} meters and never under-reports a latency percentile. The registry is
 * the production one (Prometheus): it publishes the histogram buckets the percentiles are read from, which a
 * {@code SimpleMeterRegistry} omits (it does not support aggregable percentiles).
 */
class ObservabilitySummaryTest {

    @Test
    @SuppressWarnings("unchecked")
    void summarisesOnlyRagMetersWithBucketUpperBoundPercentiles() {
        MeterRegistry meters = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        meters.counter("jvm.unrelated").increment();
        meters.counter("rag.query.requests", "strategy", "basic").increment(3);
        Timer timer = Timer.builder("rag.query.latency").publishPercentileHistogram().register(meters);
        for (int ms = 1; ms <= 100; ms++) {
            timer.record(Duration.ofMillis(ms));
        }
        Map<String, Object> body = new ObservabilitySummary(meters).summary();
        List<Map<String, Object>> rows = (List<Map<String, Object>>) body.get("meters");
        assertThat(rows).extracting(r -> r.get("name")).containsExactly("rag.query.latency", "rag.query.requests");
        Map<String, Object> requests = rows.get(1);
        assertThat(requests).containsEntry("type", "counter").containsEntry("count", 3.0)
                .containsEntry("tags", Map.of("strategy", "basic"));
        Map<String, Object> latency = rows.get(0);
        assertThat(latency).containsEntry("type", "timer").containsEntry("count", 100L);
        Map<String, Double> p = (Map<String, Double>) latency.get("percentilesMs");
        assertThat(p).containsOnlyKeys("p50", "p95", "p99");
        // Upper bounds: never below the exact quantile of 1..100 ms, and ordered.
        assertThat(p.get("p50")).isGreaterThanOrEqualTo(50.0);
        assertThat(p.get("p95")).isGreaterThanOrEqualTo(95.0).isGreaterThanOrEqualTo(p.get("p50"));
        assertThat(p.get("p99")).isGreaterThanOrEqualTo(99.0).isGreaterThanOrEqualTo(p.get("p95"));
        assertThat(p.get("p99")).isLessThanOrEqualTo(200.0);
    }

    @Test
    @SuppressWarnings("unchecked")
    void aTimerWithoutObservationsHasNoPercentiles() {
        MeterRegistry meters = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);
        Timer.builder("rag.query.ttft").publishPercentileHistogram().register(meters);
        Map<String, Object> row = ((List<Map<String, Object>>) new ObservabilitySummary(meters).summary().get("meters")).getFirst();
        assertThat((Map<String, Double>) row.get("percentilesMs")).isEmpty();
    }
}
