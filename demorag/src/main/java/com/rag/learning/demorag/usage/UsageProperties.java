package com.rag.learning.demorag.usage;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Durable usage budgets and prices (ADR-0009). Budgets are limits, not prices; prices are entered by the owner
 * and never invented. A cloud model without a price is refused before any call (NFR-COST-001).
 *
 * <ul>
 *   <li>{@code rag.budget.per-request-tokens}: estimated input plus output tokens of one provider call;</li>
 *   <li>{@code rag.budget.subject-daily-tokens}, {@code rag.budget.subject-daily-cost}: per principal and UTC day;</li>
 *   <li>{@code rag.budget.global-daily-cost}: all principals together, per UTC day;</li>
 *   <li>{@code rag.budget.estimated-output-tokens}: the output reserved for a generation before its real usage
 *       is known;</li>
 *   <li>{@code rag.pricing.name}: the price table's registry name;</li>
 *   <li>{@code rag.pricing.models}: {@code model:inputPer1k:outputPer1k} entries, comma-separated.</li>
 * </ul>
 */
@org.springframework.stereotype.Component
@ConfigurationProperties(prefix = "rag")
public class UsageProperties {

    private final Budget budget = new Budget();
    private final Pricing pricing = new Pricing();

    public Budget getBudget() {
        return budget;
    }

    public Pricing getPricing() {
        return pricing;
    }

    public static class Budget {
        private int perRequestTokens = 32_000;
        private long subjectDailyTokens = 200_000;
        private BigDecimal subjectDailyCost = new BigDecimal("1.00");
        private BigDecimal globalDailyCost = new BigDecimal("5.00");
        private int estimatedOutputTokens = 1_024;

        public int getPerRequestTokens() {
            return perRequestTokens;
        }

        public void setPerRequestTokens(int perRequestTokens) {
            this.perRequestTokens = perRequestTokens;
        }

        public long getSubjectDailyTokens() {
            return subjectDailyTokens;
        }

        public void setSubjectDailyTokens(long subjectDailyTokens) {
            this.subjectDailyTokens = subjectDailyTokens;
        }

        public BigDecimal getSubjectDailyCost() {
            return subjectDailyCost;
        }

        public void setSubjectDailyCost(BigDecimal subjectDailyCost) {
            this.subjectDailyCost = subjectDailyCost;
        }

        public BigDecimal getGlobalDailyCost() {
            return globalDailyCost;
        }

        public void setGlobalDailyCost(BigDecimal globalDailyCost) {
            this.globalDailyCost = globalDailyCost;
        }

        public int getEstimatedOutputTokens() {
            return estimatedOutputTokens;
        }

        public void setEstimatedOutputTokens(int estimatedOutputTokens) {
            this.estimatedOutputTokens = estimatedOutputTokens;
        }
    }

    public static class Pricing {
        private String name = "default";
        private List<String> models = new ArrayList<>();

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public List<String> getModels() {
            return models;
        }

        public void setModels(List<String> models) {
            this.models = models;
        }
    }
}
