package com.rag.learning.demorag.usage;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** ADR-0009 §3: prices come only from configuration, are versioned by content, and malformed entries are refused. */
class PriceTableTest {

    @Test
    void pricesAreParsedAndCostIsPerThousandTokens() {
        PriceTable table = PriceTable.of("default", List.of("model-a:0.30:2.50", " model-b:0:0 "));
        assertThat(table.price("model-a")).isPresent();
        assertThat(table.price("model-a").orElseThrow().cost(2000, 1000)).isEqualByComparingTo(new BigDecimal("3.100000"));
        assertThat(table.price("model-b").orElseThrow().cost(5000, 5000)).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(table.price("model-c")).as("an unpriced model has no price (callers fail closed)").isEmpty();
        assertThat(table.version().id()).startsWith("price:default:");
    }

    @Test
    void theVersionChangesWithAnyPriceAndNotWithFormatting() {
        String a = PriceTable.of("default", List.of("m:1.0:2")).version().id();
        assertThat(PriceTable.of("default", List.of("m:1.00:2.0")).version().id()).isEqualTo(a);
        assertThat(PriceTable.of("default", List.of("m:1.01:2")).version().id()).isNotEqualTo(a);
        assertThat(PriceTable.of("default", List.of("m:1.0:2", "n:0:0")).version().id()).isNotEqualTo(a);
    }

    @Test
    void malformedNegativeOrDuplicateEntriesAreRefused() {
        assertThatThrownBy(() -> PriceTable.of("default", List.of("m:1"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PriceTable.of("default", List.of("m:one:2"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PriceTable.of("default", List.of("m:-1:2"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PriceTable.of("default", List.of("m:1:2", "m:1:2"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PriceTable.of("default", List.of("bad model:1:2"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void tokenEstimatesRoundUp() {
        assertThat(BudgetGuard.estimateTokens(null)).isZero();
        assertThat(BudgetGuard.estimateTokens("")).isZero();
        assertThat(BudgetGuard.estimateTokens("abcde")).isEqualTo(2);
        assertThat(BudgetGuard.modelVersion("gemini-2.5-flash").name()).isEqualTo("gemini-2-5-flash");
    }
}
