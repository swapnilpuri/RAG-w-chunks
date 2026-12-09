package com.rag.learning.demorag.controller;

import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/** SEC-002 / AC-M1.4-01: debug routes return 404 with the conflicting dev + production profiles (fail closed). */
@ActiveProfiles({"dev", "production"})
class DebugEndpointsDevAndProductionProfilesTest extends AbstractDebugEndpointsDisabledTest {

    @Override
    void assertActiveProfiles() {
        assertThat(env.getActiveProfiles()).containsExactlyInAnyOrder("dev", "production");
    }
}
