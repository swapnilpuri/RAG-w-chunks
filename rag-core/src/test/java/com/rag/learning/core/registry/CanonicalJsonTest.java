package com.rag.learning.core.registry;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CanonicalJsonTest {

    @Test
    void sortsKeysRecursivelyWhateverTheMapOrder() {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("b", 1);
        a.put("a", Map.of("z", true, "y", "x"));
        Map<String, Object> b = new HashMap<>();
        b.put("a", new LinkedHashMap<>(Map.of("y", "x", "z", true)));
        b.put("b", 1L);
        assertThat(CanonicalJson.write(a)).isEqualTo(CanonicalJson.write(b))
                .isEqualTo("{\"a\":{\"y\":\"x\",\"z\":true},\"b\":1}");
    }

    @Test
    void writesNumbersInOneForm() {
        assertThat(CanonicalJson.write(Map.of("n", 100.0))).isEqualTo("{\"n\":100}");
        assertThat(CanonicalJson.write(Map.of("n", 0.30))).isEqualTo("{\"n\":0.3}");
        assertThat(CanonicalJson.write(Map.of("n", 0.3f))).isEqualTo(CanonicalJson.write(Map.of("n", 0.3)));
        assertThat(CanonicalJson.write(Map.of("l", List.of(1, 2.5)))).isEqualTo("{\"l\":[1,2.5]}");
    }

    @Test
    void refusesUnsupportedValues() {
        assertThatThrownBy(() -> CanonicalJson.write(Map.of("o", new Object())))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CanonicalJson.write(Map.of("n", Double.NaN)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
