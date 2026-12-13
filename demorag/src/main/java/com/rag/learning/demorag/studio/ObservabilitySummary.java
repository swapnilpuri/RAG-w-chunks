package com.rag.learning.demorag.studio;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.distribution.CountAtBucket;
import io.micrometer.core.instrument.distribution.HistogramSnapshot;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * The in-app summary behind WF-026 until DR-G2-HD14 approves the dashboards (ADR-0006 §5): the process's own
 * {@code rag.*} meters, as counts, totals and latency estimates. Percentiles are read from the published
 * histogram buckets and reported as the bucket's upper bound (an estimate that never under-reports). Meters only:
 * no question, answer or principal appears in any tag (ADR-0006 §1).
 */
@Component
public class ObservabilitySummary {

    static final String PREFIX = "rag.";
    static final double[] QUANTILES = {0.5, 0.95, 0.99};

    private final MeterRegistry meters;

    public ObservabilitySummary(MeterRegistry meters) {
        this.meters = meters;
    }

    public Map<String, Object> summary() {
        List<Map<String, Object>> rows = new ArrayList<>();
        meters.getMeters().stream()
                .filter(m -> m.getId().getName().startsWith(PREFIX))
                .sorted(Comparator.comparing((Meter m) -> m.getId().getName())
                        .thenComparing(m -> m.getId().getTags().toString()))
                .forEach(m -> rows.add(row(m)));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("source", "in-process meters since this instance started");
        body.put("meters", rows);
        return body;
    }

    private static Map<String, Object> row(Meter meter) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("name", meter.getId().getName());
        Map<String, String> tags = new TreeMap<>();
        for (Tag t : meter.getId().getTags()) {
            tags.put(t.getKey(), t.getValue());
        }
        row.put("tags", tags);
        switch (meter) {
            case Timer t -> {
                row.put("type", "timer");
                row.put("count", t.count());
                row.put("meanMs", round(t.mean(TimeUnit.MILLISECONDS)));
                row.put("maxMs", round(t.max(TimeUnit.MILLISECONDS)));
                row.put("percentilesMs", percentiles(t.takeSnapshot(), 1e-6));
            }
            case DistributionSummary s -> {
                row.put("type", "summary");
                row.put("count", s.count());
                row.put("total", round(s.totalAmount()));
                row.put("max", round(s.max()));
            }
            case Counter c -> {
                row.put("type", "counter");
                row.put("count", round(c.count()));
            }
            case FunctionCounter c -> {
                row.put("type", "counter");
                row.put("count", round(c.count()));
            }
            case Gauge g -> {
                row.put("type", "gauge");
                row.put("value", round(g.value()));
            }
            default -> row.put("type", meter.getId().getType().name().toLowerCase());
        }
        return row;
    }

    /**
     * Upper bounds of the buckets holding each quantile; empty when no histogram is published or nothing was
     * recorded. Bucket bounds of a timer are nanoseconds, so {@code scale} converts them.
     */
    static Map<String, Double> percentiles(HistogramSnapshot snapshot, double scale) {
        Map<String, Double> out = new LinkedHashMap<>();
        CountAtBucket[] buckets = snapshot.histogramCounts();
        long total = snapshot.count();
        if (buckets.length == 0 || total == 0) {
            return out;
        }
        for (double q : QUANTILES) {
            double rank = Math.ceil(q * total);
            Double bound = null;
            for (CountAtBucket b : buckets) { // cumulative counts, ascending bounds
                if (b.count() >= rank) {
                    bound = b.bucket() * scale;
                    break;
                }
            }
            if (bound == null) {
                bound = snapshot.max() * scale; // beyond the last bucket: the observed maximum
            }
            out.put("p" + Math.round(q * 100), round(bound));
        }
        return out;
    }

    private static double round(double v) {
        return Double.isFinite(v) ? Math.round(v * 1000.0) / 1000.0 : 0.0;
    }
}
