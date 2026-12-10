package com.rag.learning.db.it;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The db-it profile wiring itself (no database needed): Failsafe runs *IT classes with the lane marker
 * and a build-owned working directory, and the provider credentials are dummies. CI also runs this
 * class alone in the dependency preparation step so that Failsafe's JUnit provider is resolved before
 * the offline run.
 */
class DbItLaneSelfCheckIT {

    @Test
    void failsafeRunsInTheDatabaseLaneWithIsolatedSettings() {
        assertThat(System.getProperty("rag.it.lane")).isEqualTo("db");
        Path workDir = Path.of(System.getProperty("user.dir"));
        assertThat(workDir.getFileName().toString()).isEqualTo("it-work");
        assertThat(Files.exists(workDir.resolve(".env"))).isFalse();
        assertThat(System.getenv("GOOGLE_API_KEY")).isEqualTo("hermetic-test-dummy-not-a-key");
        assertThat(System.getenv("GEMINI_API_KEY")).isEqualTo("hermetic-test-dummy-not-a-key");
    }
}
