package com.rag.learning.core.citation;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SourceSpanTest {

    @Test
    void resolvesOnlyWhenTheStoredTextHasTheSpanLength() {
        SourceSpan span = new SourceSpan(10L, 15L);
        assertThat(span.statusFor("hello")).isEqualTo(SourceSpan.Status.RESOLVED);
        assertThat(span.statusFor("hello!")).isEqualTo(SourceSpan.Status.INCONSISTENT);
        assertThat(span.statusFor(null)).isEqualTo(SourceSpan.Status.INCONSISTENT);
        assertThat(SourceSpan.unavailable().statusFor("hello")).isEqualTo(SourceSpan.Status.UNAVAILABLE);
    }

    @Test
    void rejectsMalformedSpans() {
        assertThatThrownBy(() -> new SourceSpan(5L, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SourceSpan(-1L, 3L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SourceSpan(3L, 3L)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void consecutiveChunksFollowTheOverlapRule() {
        assertThat(SourceSpan.consecutive(new SourceSpan(0L, 1000L), new SourceSpan(800L, 1700L))).isTrue();
        assertThat(SourceSpan.consecutive(new SourceSpan(0L, 1000L), new SourceSpan(1000L, 1500L))).isTrue();
        assertThat(SourceSpan.consecutive(new SourceSpan(0L, 1000L), new SourceSpan(1001L, 1500L))).isFalse();
        assertThat(SourceSpan.consecutive(new SourceSpan(0L, 1000L), new SourceSpan(200L, 900L))).isFalse();
        assertThat(SourceSpan.consecutive(SourceSpan.unavailable(), new SourceSpan(0L, 5L))).isFalse();
    }
}
