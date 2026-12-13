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

    @Test
    void theContentKeyIsTheHashPrefixAsATwosComplementLong() {
        // Same value as PostgreSQL ('x' || prefix)::bit(64)::bigint (asserted against the database in RegistryGrantsIT).
        assertThat(ContentAddressedId.contentKey("0000000000000001")).isEqualTo(1L);
        assertThat(ContentAddressedId.contentKey("7fffffffffffffff")).isEqualTo(Long.MAX_VALUE);
        assertThat(ContentAddressedId.contentKey("8000000000000000")).isEqualTo(Long.MIN_VALUE);
        assertThat(ContentAddressedId.contentKey("ffffffffffffffff")).isEqualTo(-1L);
        ContentAddressedId a = ContentAddressedId.of(ContentAddressedId.Kind.MODEL, "m", Map.of("k", 1));
        assertThat(a.contentKey()).isEqualTo(Long.parseUnsignedLong(a.hash(), 16));
        assertThatThrownBy(() -> ContentAddressedId.contentKey("abc")).isInstanceOf(IllegalArgumentException.class);
    }
}
