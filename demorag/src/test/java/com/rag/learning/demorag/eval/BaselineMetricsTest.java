package com.rag.learning.demorag.eval;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** ADR-0008 §3: the standard retrieval metrics and the seeded bootstrap, on hand-computed cases. */
class BaselineMetricsTest {

    final StandardMetrics m = new StandardMetrics();
    final List<String> ranked = List.of("x.md", "a.md", "y.md", "b.md");
    final Set<String> relevant = Set.of("a.md", "b.md");

    @Test
    void metricsMatchHandComputedValues() {
        assertThat(m.recallAtK().score(ranked, relevant)).isEqualTo(1.0);
        assertThat(m.precisionAtK().score(ranked, relevant)).isEqualTo(0.5);
        assertThat(m.mrr().score(ranked, relevant)).isEqualTo(0.5);
        double dcg = 1 / (Math.log(3) / Math.log(2)) + 1 / (Math.log(5) / Math.log(2));
        double ideal = 1 + 1 / (Math.log(3) / Math.log(2));
        assertThat(m.ndcgAtK().score(ranked, relevant)).isCloseTo(dcg / ideal, within(1e-12));
        assertThat(m.hitAtK().score(ranked, relevant)).isEqualTo(1.0);
    }

    @Test
    void emptyRankingScoresZero() {
        for (BaselineMetric metric : List.of(m.recallAtK(), m.precisionAtK(), m.mrr(), m.ndcgAtK(), m.hitAtK())) {
            assertThat(metric.score(List.of(), relevant)).as(metric.name()).isZero();
        }
    }

    @Test
    void onlyTheTopFiveCount() {
        List<String> late = List.of("1", "2", "3", "4", "5", "a.md");
        assertThat(m.hitAtK().score(late, relevant)).isZero();
        assertThat(m.mrr().score(late, relevant)).as("MRR is not cut off").isEqualTo(1.0 / 6);
    }

    @Test
    void bootstrapIsSeededAndBracketsTheMean() {
        List<Double> values = List.of(0.0, 1.0, 1.0, 0.5, 0.0, 1.0, 0.25, 0.75);
        BaselineRunner.Estimate a = BaselineRunner.estimate(values, 7L, 1000);
        BaselineRunner.Estimate b = BaselineRunner.estimate(values, 7L, 1000);
        assertThat(a).isEqualTo(b);
        assertThat(a.mean()).isEqualTo(4.5 / 8);
        assertThat(a.low()).isLessThanOrEqualTo(a.mean());
        assertThat(a.high()).isGreaterThanOrEqualTo(a.mean());
        assertThat(BaselineRunner.estimate(List.of(), 7L, 1000).mean()).isNaN();
        assertThat(BaselineRunner.estimate(List.of(0.4, 0.4), 1L, 100)).isEqualTo(new BaselineRunner.Estimate(0.4, 0.4, 0.4));
    }
}
