package com.rag.learning.core.scope;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** THREAT_MODEL T-04: scope ids that reach SQL or a storage path are validated first. */
class KnowledgeBaseIdTest {

    @Test
    void acceptsTheDefaultAndOrdinaryIds() {
        assertThat(KnowledgeBaseId.DEFAULT.value()).isEqualTo("kb-default");
        assertThat(new KnowledgeBaseId("kb-payments-2").value()).isEqualTo("kb-payments-2");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "default", "kb-", "KB-x", "kb-x'--", "kb-x;drop", "kb-../etc", "kb-x y", "kb-é",
            "kb-aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"})
    void refusesAnythingElse(String value) {
        assertThat(KnowledgeBaseId.isValid(value)).isFalse();
        assertThatThrownBy(() -> new KnowledgeBaseId(value)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesNull() {
        assertThat(KnowledgeBaseId.isValid(null)).isFalse();
    }
}
