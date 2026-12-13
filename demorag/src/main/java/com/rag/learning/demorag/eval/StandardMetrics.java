package com.rag.learning.demorag.eval;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Set;

/**
 * The retrieval metrics of Baseline-0 at k = {@value #K} (ADR-0008 §4): Recall@k, Precision@k, MRR, nDCG@k
 * (binary relevance) and Hit@k, at document level. Rank positions count distinct documents in rank order.
 */
@Configuration(proxyBeanMethods = false)
public class StandardMetrics {

    public static final int K = 5;

    static List<String> top(List<String> ranked) {
        return ranked.subList(0, Math.min(K, ranked.size()));
    }

    static BaselineMetric metric(String name, java.util.function.BiFunction<List<String>, Set<String>, Double> f) {
        return new BaselineMetric() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public double score(List<String> ranked, Set<String> relevant) {
                return f.apply(ranked, relevant);
            }
        };
    }

    @Bean
    BaselineMetric recallAtK() {
        return metric("recall@" + K, (r, rel) -> rel.isEmpty() ? 0.0
                : top(r).stream().filter(rel::contains).count() / (double) rel.size());
    }

    @Bean
    BaselineMetric precisionAtK() {
        return metric("precision@" + K, (r, rel) -> top(r).isEmpty() ? 0.0
                : top(r).stream().filter(rel::contains).count() / (double) top(r).size());
    }

    @Bean
    BaselineMetric mrr() {
        return metric("mrr", (r, rel) -> {
            for (int i = 0; i < r.size(); i++) {
                if (rel.contains(r.get(i))) {
                    return 1.0 / (i + 1);
                }
            }
            return 0.0;
        });
    }

    @Bean
    BaselineMetric ndcgAtK() {
        return metric("ndcg@" + K, (r, rel) -> {
            List<String> top = top(r);
            double dcg = 0;
            for (int i = 0; i < top.size(); i++) {
                dcg += rel.contains(top.get(i)) ? 1.0 / (Math.log(i + 2) / Math.log(2)) : 0.0;
            }
            double ideal = 0;
            for (int i = 0; i < Math.min(K, rel.size()); i++) {
                ideal += 1.0 / (Math.log(i + 2) / Math.log(2));
            }
            return ideal == 0 ? 0.0 : dcg / ideal;
        });
    }

    @Bean
    BaselineMetric hitAtK() {
        return metric("hit@" + K, (r, rel) -> top(r).stream().anyMatch(rel::contains) ? 1.0 : 0.0);
    }
}
