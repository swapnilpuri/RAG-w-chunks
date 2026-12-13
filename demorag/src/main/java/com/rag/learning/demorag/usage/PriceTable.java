package com.rag.learning.demorag.usage;

import com.rag.learning.core.registry.ContentAddressedId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * A price table (ADR-0009 §3): model id to the price per 1,000 input and output tokens, registered as an
 * immutable registry version of kind PRICE. Changing any price gives a new version id, and every ledger row
 * records the version it used (FR-OBS-007). Built only from configuration; nothing is invented.
 */
public final class PriceTable {

    /** One model's prices per 1,000 tokens. */
    public record Price(BigDecimal inputPer1k, BigDecimal outputPer1k) {

        public BigDecimal cost(long inputTokens, long outputTokens) {
            return inputPer1k.multiply(BigDecimal.valueOf(inputTokens))
                    .add(outputPer1k.multiply(BigDecimal.valueOf(outputTokens)))
                    .divide(BigDecimal.valueOf(1000), 6, RoundingMode.HALF_UP);
        }
    }

    static final Pattern MODEL = Pattern.compile("^[A-Za-z0-9._/-]{1,100}$");

    private final Map<String, Price> prices;
    private final ContentAddressedId version;

    private PriceTable(Map<String, Price> prices, ContentAddressedId version) {
        this.prices = prices;
        this.version = version;
    }

    /**
     * Parses {@code model:inputPer1k:outputPer1k} entries. Refuses malformed, negative or duplicate entries, so a
     * typo can never silently price a model at zero.
     */
    public static PriceTable of(String name, List<String> entries) {
        Map<String, Price> prices = new TreeMap<>();
        for (String raw : entries == null ? List.<String>of() : entries) {
            String entry = raw == null ? "" : raw.trim();
            if (entry.isEmpty()) {
                continue;
            }
            String[] parts = entry.split(":");
            if (parts.length != 3 || !MODEL.matcher(parts[0]).matches()) {
                throw new IllegalArgumentException("rag.pricing.models entries are model:inputPer1k:outputPer1k");
            }
            BigDecimal in;
            BigDecimal out;
            try {
                in = new BigDecimal(parts[1]);
                out = new BigDecimal(parts[2]);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("rag.pricing.models: the price of " + parts[0] + " is not a number");
            }
            if (in.signum() < 0 || out.signum() < 0) {
                throw new IllegalArgumentException("rag.pricing.models: the price of " + parts[0] + " is negative");
            }
            if (prices.put(parts[0], new Price(in.stripTrailingZeros(), out.stripTrailingZeros())) != null) {
                throw new IllegalArgumentException("rag.pricing.models: " + parts[0] + " is priced twice");
            }
        }
        Map<String, Object> body = new LinkedHashMap<>();
        Map<String, Object> models = new TreeMap<>();
        prices.forEach((model, price) -> models.put(model, Map.of(
                "inputPer1k", price.inputPer1k().toPlainString(), "outputPer1k", price.outputPer1k().toPlainString())));
        body.put("models", models);
        body.put("unit", "per 1000 tokens");
        return new PriceTable(Collections.unmodifiableMap(prices),
                ContentAddressedId.of(ContentAddressedId.Kind.PRICE, name, body));
    }

    public Optional<Price> price(String model) {
        return Optional.ofNullable(prices.get(model));
    }

    public ContentAddressedId version() {
        return version;
    }
}
