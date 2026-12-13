package com.rag.learning.demorag.trace;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** THREAT_MODEL T-14: FULL capture only with the dev profile on a loopback listener. */
class TraceCaptureGuardTest {

    @Test
    void fullCaptureIsRefusedOutsideDevOrWithoutALoopbackListener() {
        assertThatThrownBy(() -> TraceCaptureGuard.check(TraceCapture.FULL, false, "127.0.0.1"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("'dev' profile");
        assertThatThrownBy(() -> TraceCaptureGuard.check(TraceCapture.FULL, true, null))
                .hasMessageContaining("loopback");
        assertThatThrownBy(() -> TraceCaptureGuard.check(TraceCapture.FULL, true, "0.0.0.0"))
                .hasMessageContaining("loopback");
        assertThatThrownBy(() -> TraceCaptureGuard.check(TraceCapture.FULL, true, "no-such-host.invalid"))
                .hasMessageContaining("loopback");
        assertThatThrownBy(() -> TraceCaptureGuard.check(TraceCapture.FULL, true, "localhost.localdomain"))
                .as("a name other than localhost is never resolved, so it is not trusted").hasMessageContaining("loopback");
    }

    @Test
    void theLoopbackCheckParsesLiteralsAndResolvesNoName() {
        org.assertj.core.api.Assertions.assertThat(TraceCaptureGuard.isLoopbackLiteral("localhost")).isTrue();
        org.assertj.core.api.Assertions.assertThat(TraceCaptureGuard.isLoopbackLiteral("127.0.0.2")).isTrue();
        org.assertj.core.api.Assertions.assertThat(TraceCaptureGuard.isLoopbackLiteral("[::1]")).isTrue();
        org.assertj.core.api.Assertions.assertThat(TraceCaptureGuard.isLoopbackLiteral("10.0.0.1")).isFalse();
        org.assertj.core.api.Assertions.assertThat(TraceCaptureGuard.isLoopbackLiteral("no-such-host.invalid")).isFalse();
        org.assertj.core.api.Assertions.assertThat(TraceCaptureGuard.isLoopbackLiteral("")).isFalse();
    }

    @Test
    void fullCaptureIsAllowedForDevOnLoopbackAndTheOtherModesAlways() {
        assertThatCode(() -> TraceCaptureGuard.check(TraceCapture.FULL, true, "127.0.0.1")).doesNotThrowAnyException();
        assertThatCode(() -> TraceCaptureGuard.check(TraceCapture.FULL, true, "::1")).doesNotThrowAnyException();
        assertThatCode(() -> TraceCaptureGuard.check(TraceCapture.REDACTED, false, null)).doesNotThrowAnyException();
        assertThatCode(() -> TraceCaptureGuard.check(TraceCapture.NONE, false, "0.0.0.0")).doesNotThrowAnyException();
    }
}
