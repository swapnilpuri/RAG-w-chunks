package com.rag.learning.demorag.controller;

import static org.assertj.core.api.Assertions.assertThat;

/** SEC-002 / AC-M1.4-01: debug routes return 404 with the default profile (no profile activated). */
class DebugEndpointsDefaultProfileTest extends AbstractDebugEndpointsDisabledTest {

    @Override
    void assertActiveProfiles() {
        assertThat(env.getActiveProfiles()).isEmpty();
        assertThat(env.getDefaultProfiles()).containsExactly("default");
    }
}
