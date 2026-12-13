package com.rag.learning.demorag.eval;

import com.rag.learning.core.registry.ContentAddressedId;
import com.rag.learning.demorag.config.ProviderProperties;
import com.rag.learning.demorag.service.ContextBuilder;
import com.rag.learning.demorag.service.RagQuery;
import com.rag.learning.demorag.service.RagRetrieval;
import com.rag.learning.demorag.strategy.StrategyExecutor;
import com.rag.learning.demorag.strategy.StrategyRegistry;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * The baseline runner (ADR-0008; AC-M3.1-01, AC-M3.1-06, TEST-005). For each strategy it runs every question of the
 * dataset through {@link StrategyExecutor} in retrieval-only mode, so no generation call is made, and scores the
 * ranked documents with every {@link BaselineMetric} (document-level relevance), with seeded bootstrap 95%
 * confidence intervals, plus abstention accuracy (NO_EVIDENCE on unanswerable questions, FR-GEVAL-004).
 *
 * <p>The query vectors come from the embedding profile given in the inputs. The runner refuses a profile that is
 * neither synthetic nor recorded while cloud calls are disabled. Each strategy is reported under its version for
 * that profile (ADR-0005: another embedding profile is another version). The deterministic part of the report
 * ({@link Report#deterministicSection()}) is reproduced byte for byte by a re-run with the same inputs; latency
 * is reported separately and not gated.
 */
@Component
public class BaselineRunner {

    /** The pinned inputs of a run. */
    public record Inputs(List<BaselineQuestion> questions, String datasetName, String datasetSha256,
                         List<String> strategies, ContentAddressedId embeddingProfile, String corpusFingerprint,
                         long seed, int resamples) {
    }

    /** A metric's mean and percentile 95% interval over the answerable questions. */
    public record Estimate(double mean, double low, double high) {
    }

    /** The results of one strategy. */
    public record StrategyResult(String name, String configId, String legacyId, Map<String, Estimate> metrics,
                                 int truePositives, int falsePositives, int falseNegatives, int trueNegatives,
                                 long[] latencyNanos) {
    }

    /** A run's results and its rendering. */
    public record Report(Inputs inputs, List<StrategyResult> results) {

        static String f(double x) {
            return Double.isNaN(x) ? "n/a" : String.format(Locale.ROOT, "%.4f", x);
        }

        /** Inputs, retrieval metrics and abstention: identical for identical inputs (AC-M3.1-06). */
        public String deterministicSection() {
            Inputs in = inputs;
            long answerable = in.questions().stream().filter(BaselineQuestion::shouldAnswer).count();
            StringBuilder s = new StringBuilder();
            s.append("## Inputs\n\n| Input | Value |\n|---|---|\n");
            s.append("| Dataset | `").append(in.datasetName()).append("`, sha256 `").append(in.datasetSha256()).append("`, ")
                    .append(in.questions().size()).append(" questions (").append(answerable).append(" answerable, ")
                    .append(in.questions().size() - answerable).append(" unanswerable) |\n");
            s.append("| Embedding profile | `").append(in.embeddingProfile().id()).append("` (").append(
                    in.embeddingProfile().canonicalBody().contains("\"synthetic\":true") ? "synthetic" : "recorded")
                    .append(") |\n");
            s.append("| Corpus fingerprint | `").append(in.corpusFingerprint()).append("` |\n");
            for (StrategyResult r : results) {
                s.append("| Strategy `").append(r.name()).append("` | `").append(r.configId()).append("` (v1 id `")
                        .append(r.legacyId()).append("`) |\n");
            }
            s.append("| Bootstrap | seed ").append(in.seed()).append(", ").append(in.resamples())
                    .append(" resamples, percentile 95% intervals |\n\n");
            s.append("## Retrieval metrics (document level, answerable questions)\n\n");
            s.append("| Strategy | Metric | Mean | 95% CI |\n|---|---|---|---|\n");
            for (StrategyResult r : results) {
                for (Map.Entry<String, Estimate> m : r.metrics().entrySet()) {
                    s.append("| ").append(r.name()).append(" | ").append(m.getKey()).append(" | ").append(f(m.getValue().mean()))
                            .append(" | [").append(f(m.getValue().low())).append(", ").append(f(m.getValue().high())).append("] |\n");
                }
            }
            s.append("\n## Abstention (NO_EVIDENCE expected exactly on unanswerable questions)\n\n");
            s.append("| Strategy | TP | FP | FN | TN | Precision | Recall | Accuracy |\n|---|---|---|---|---|---|---|---|\n");
            for (StrategyResult r : results) {
                int tp = r.truePositives(), fp = r.falsePositives(), fn = r.falseNegatives(), tn = r.trueNegatives();
                s.append("| ").append(r.name()).append(" | ").append(tp).append(" | ").append(fp).append(" | ").append(fn)
                        .append(" | ").append(tn).append(" | ").append(f(tp + fp == 0 ? Double.NaN : tp / (double) (tp + fp)))
                        .append(" | ").append(f(tp + fn == 0 ? Double.NaN : tp / (double) (tp + fn)))
                        .append(" | ").append(f((tp + tn) / (double) Math.max(1, tp + fp + fn + tn))).append(" |\n");
            }
            return s.toString();
        }

        /** Retrieval latency per strategy (reported, not gated, not reproducible). */
        public String latencySection() {
            StringBuilder s = new StringBuilder("## Retrieval latency (this run; not gated)\n\n| Strategy | p50 ms | p95 ms | p99 ms |\n|---|---|---|---|\n");
            for (StrategyResult r : results) {
                long[] sorted = r.latencyNanos().clone();
                Arrays.sort(sorted);
                s.append("| ").append(r.name()).append(" | ").append(ms(sorted, 0.50)).append(" | ").append(ms(sorted, 0.95))
                        .append(" | ").append(ms(sorted, 0.99)).append(" |\n");
            }
            return s.toString();
        }

        static String ms(long[] sorted, double q) {
            if (sorted.length == 0) {
                return "n/a";
            }
            int i = (int) Math.ceil(q * sorted.length) - 1;
            return String.format(Locale.ROOT, "%.1f", sorted[Math.max(0, i)] / 1e6);
        }
    }

    private final StrategyExecutor executor;
    private final List<BaselineMetric> metrics;
    private final ProviderProperties provider;

    public BaselineRunner(StrategyExecutor executor, List<BaselineMetric> metrics, ProviderProperties provider) {
        this.executor = executor;
        this.metrics = metrics.stream().sorted(Comparator.comparing(BaselineMetric::name)).toList();
        this.provider = provider;
    }

    public Report run(Inputs in) {
        String body = in.embeddingProfile().canonicalBody();
        boolean offline = body.contains("\"provider\":\"synthetic\"") || body.contains("\"provider\":\"recorded\"");
        if (!offline && !provider.isCloudEnabled()) {
            throw new IllegalStateException("The baseline runner refuses a cloud embedding profile while "
                    + "rag.provider.cloud-enabled is false; use the synthetic or a recorded embedding profile.");
        }
        List<StrategyResult> results = new ArrayList<>();
        for (String name : in.strategies()) {
            StrategyRegistry.Entry entry = executor.resolve(name);
            String configId = StrategyRegistry.version(entry.strategy(), in.embeddingProfile().id()).id();
            Map<String, List<Double>> scores = new LinkedHashMap<>();
            metrics.forEach(m -> scores.put(m.name(), new ArrayList<>()));
            int tp = 0, fp = 0, fn = 0, tn = 0;
            long[] latency = new long[in.questions().size()];
            int qi = 0;
            for (BaselineQuestion q : in.questions()) {
                long t0 = System.nanoTime();
                RagRetrieval retrieval = executor.retrieve(entry, RagQuery.anonymous(q.question()));
                latency[qi++] = System.nanoTime() - t0;
                boolean abstained = retrieval.evidence().isEmpty();
                if (q.shouldAnswer()) {
                    if (abstained) {
                        fp++;
                    } else {
                        tn++;
                    }
                    List<String> ranked = retrieval.evidence().stream()
                            .filter(i -> i.kind() == ContextBuilder.Kind.MATCH)
                            .map(i -> i.chunk().getFilename()).distinct().toList();
                    for (BaselineMetric m : metrics) {
                        scores.get(m.name()).add(m.score(ranked, q.expectedSources()));
                    }
                } else if (abstained) {
                    tp++;
                } else {
                    fn++;
                }
            }
            Map<String, Estimate> estimates = new LinkedHashMap<>();
            for (Map.Entry<String, List<Double>> e : scores.entrySet()) {
                estimates.put(e.getKey(), estimate(e.getValue(), in.seed() + 31L * e.getKey().hashCode() + name.hashCode(),
                        in.resamples()));
            }
            results.add(new StrategyResult(name, configId, entry.strategy().legacyId(), estimates, tp, fp, fn, tn, latency));
        }
        return new Report(in, results);
    }

    /** Mean and seeded percentile bootstrap interval (resampling questions with replacement). */
    static Estimate estimate(List<Double> values, long seed, int resamples) {
        int n = values.size();
        if (n == 0) {
            return new Estimate(Double.NaN, Double.NaN, Double.NaN);
        }
        double mean = values.stream().mapToDouble(Double::doubleValue).sum() / n;
        SplittableRandom random = new SplittableRandom(seed);
        double[] means = new double[resamples];
        for (int r = 0; r < resamples; r++) {
            double sum = 0;
            for (int i = 0; i < n; i++) {
                sum += values.get(random.nextInt(n));
            }
            means[r] = sum / n;
        }
        Arrays.sort(means);
        int lo = (int) Math.floor(0.025 * resamples);
        int hi = Math.max(lo, (int) Math.ceil(0.975 * resamples) - 1);
        return new Estimate(mean, means[lo], means[hi]);
    }
}
