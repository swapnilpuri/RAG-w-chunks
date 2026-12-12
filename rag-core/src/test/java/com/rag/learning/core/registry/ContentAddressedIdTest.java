package com.rag.learning.core.registry;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContentAddressedIdTest {

    @Test
    void sameBodySameIdAndAnyParameterChangeGivesANewVersion() {
        ContentAddressedId a = ContentAddressedId.of(ContentAddressedId.Kind.STRATEGY, "baseline-dense",
                Map.of("topK", 5, "threshold", 0.3));
        ContentAddressedId b = ContentAddressedId.of(ContentAddressedId.Kind.STRATEGY, "baseline-dense",
                Map.of("threshold", 0.3, "topK", 5));
        ContentAddressedId c = ContentAddressedId.of(ContentAddressedId.Kind.STRATEGY, "baseline-dense",
                Map.of("topK", 6, "threshold", 0.3));
        assertThat(a.id()).isEqualTo(b.id()).matches(ContentAddressedId.ID).startsWith("strategy:baseline-dense:");
        assertThat(c.id()).isNotEqualTo(a.id());
        assertThat(a.bodySha256()).hasSize(64).startsWith(a.hash());
        assertThat(ContentAddressedId.isValid(a.id())).isTrue();
    }

    @Test
    void refusesInvalidNamesAndIds() {
        assertThatThrownBy(() -> ContentAddressedId.of(ContentAddressedId.Kind.MODEL, "Bad Name", Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(ContentAddressedId.isValid("strategy:x:123")).isFalse();
        assertThat(ContentAddressedId.isValid("strategy:x:0123456789abcdef' OR 1=1")).isFalse();
        assertThat(ContentAddressedId.isValid(null)).isFalse();
    }
}
