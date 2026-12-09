package com.rag.learning.demorag.controller;

import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * SEC-002: profile matrix for {@link DebugController} registration and the local-only startup
 * boundary, checked on a minimal context (fast, no web server, no provider beans).
 */
class DebugControllerActivationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(VectorStore.class, () -> mock(VectorStore.class))
            .withUserConfiguration(DebugController.class);

    private ApplicationContextRunner withProfiles(String... profiles) {
        return runner.withInitializer(ctx -> ctx.getEnvironment().setActiveProfiles(profiles));
    }

    @Test
    void notRegisteredWithoutProfiles() {
        runner.withPropertyValues("server.address=127.0.0.1")
                .run(ctx -> assertThat(ctx).hasNotFailed().doesNotHaveBean(DebugController.class));
    }

    @Test
    void notRegisteredForTestProdOrProductionEvenWithDev() {
        for (String[] profiles : new String[][] {
                {"test"}, {"prod"}, {"production"}, {"dev", "test"}, {"dev", "prod"}, {"dev", "production"},
                {"dev", "test", "prod"}}) {
            withProfiles(profiles).withPropertyValues("server.address=127.0.0.1")
                    .run(ctx -> assertThat(ctx).hasNotFailed().doesNotHaveBean(DebugController.class));
        }
    }

    @Test
    void registeredForDevWithLoopbackListener() {
        for (String address : new String[] {"127.0.0.1", "::1", "localhost"}) {
            withProfiles("dev").withPropertyValues("server.address=" + address)
                    .run(ctx -> assertThat(ctx).hasNotFailed().hasSingleBean(DebugController.class));
        }
    }

    @Test
    void devWithoutLoopbackListenerFailsToStart() {
        withProfiles("dev")
                .run(ctx -> assertThat(ctx).hasFailed().getFailure()
                        .rootCause().isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("server.address is not set"));
        for (String address : new String[] {"0.0.0.0", "::", "192.0.2.10", "debug-host.invalid"}) {
            withProfiles("dev").withPropertyValues("server.address=" + address)
                    .run(ctx -> assertThat(ctx).hasFailed().getFailure()
                            .hasStackTraceContaining("IllegalStateException")
                            .hasStackTraceContaining("server.address '" + address + "'"));
        }
    }
}
