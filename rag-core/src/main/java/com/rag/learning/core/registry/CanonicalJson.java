package com.rag.learning.core.registry;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Canonical JSON of a configuration body (ADR-0005): object keys sorted by code point, no insignificant
 * whitespace, and numbers in one form (integral values without a fraction, other values as the shortest
 * decimal that round-trips the double). Equal configurations therefore have byte-equal bodies and equal ids,
 * whatever the map implementation or the numeric type they were built from.
 *
 * <p>Accepted values: {@code null}, {@link String}, {@link Boolean}, {@link Number}, {@link Enum} (written as
 * its name), {@link Map} with string keys, and {@link List}. Anything else is refused, so a body can never
 * depend on an object's {@code toString}.
 */
public final class CanonicalJson {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true);

    private CanonicalJson() {
    }

    public static String write(Map<String, ?> body) {
        try {
            return MAPPER.writeValueAsString(normalize(body));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("configuration body cannot be serialised", e);
        }
    }

    private static Object normalize(Object value) {
        if (value == null || value instanceof String || value instanceof Boolean) {
            return value;
        }
        if (value instanceof Enum<?> e) {
            return e.name();
        }
        if (value instanceof Number n) {
            return number(n);
        }
        if (value instanceof Map<?, ?> map) {
            TreeMap<String, Object> sorted = new TreeMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String key)) {
                    throw new IllegalArgumentException("configuration keys must be strings");
                }
                sorted.put(key, normalize(entry.getValue()));
            }
            return sorted;
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            for (Object item : list) {
                out.add(normalize(item));
            }
            return out;
        }
        throw new IllegalArgumentException("unsupported configuration value type: " + value.getClass().getName());
    }

    private static Object number(Number n) {
        double d = n.doubleValue();
        if (Double.isNaN(d) || Double.isInfinite(d)) {
            throw new IllegalArgumentException("configuration numbers must be finite");
        }
        // Float.toString / Double.toString give the shortest decimal that round-trips in the value's own type,
        // so 0.3f and 0.3 both become 0.3 (widening 0.3f to double first would not).
        BigDecimal exact = n instanceof Float f ? new BigDecimal(Float.toString(f))
                : n instanceof Double ? new BigDecimal(Double.toString(d)) : new BigDecimal(n.toString());
        BigDecimal stripped = exact.stripTrailingZeros();
        if (stripped.scale() <= 0) {
            return stripped.toBigIntegerExact();
        }
        return stripped;
    }
}
