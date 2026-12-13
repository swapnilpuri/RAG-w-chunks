package com.rag.learning.demorag.eval;

import java.util.List;
import java.util.Set;

/**
 * A deterministic retrieval metric of the baseline runner (ADR-0008 §4; the metric SPI of NFR-EXT-001): a score in
 * [0, 1] for one question from the ranked, de-duplicated relevant-unit list (documents) and the relevant set.
 * Adding a metric is declaring a bean; the runner does not change.
 */
public interface BaselineMetric {

    /** The report name, for example {@code recall@5}. */
    String name();

    double score(List<String> ranked, Set<String> relevant);
}
