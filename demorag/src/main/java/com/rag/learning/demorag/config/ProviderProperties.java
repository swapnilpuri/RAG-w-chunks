package com.rag.learning.demorag.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Model provider call limits for the query path (Batch 2B, PERF-004), validated at startup. A call that
 * exceeds its timeout is abandoned and reported as PROVIDER_TIMEOUT; after {@link #failureThreshold}
 * consecutive provider failures the circuit opens for {@link #openDuration} and calls fail fast with
 * PROVIDER_UNAVAILABLE, without reaching the provider.
 */
@Data
@Component
@Validated
@ConfigurationProperties(prefix = "rag.provider")
public class ProviderProperties {

    /** Upper bound of the end-to-end chat generation call. */
    @NotNull
    private Duration generationTimeout = Duration.ofSeconds(60);

    /** Upper bound of the end-to-end query embedding call (including the client's own retries). */
    @NotNull
    private Duration queryEmbeddingTimeout = Duration.ofSeconds(30);

    /** Consecutive provider failures (timeouts, unavailability) that open the circuit. */
    @Min(1)
    @Max(1000)
    private int failureThreshold = 5;

    /** How long an open circuit rejects calls before one trial call is let through. */
    @NotNull
    private Duration openDuration = Duration.ofSeconds(30);

    /**
     * Maximum provider operations outstanding at once (REV-B2B-05). A slot is held until the operation's
     * thread has finished, also after its caller timed out; a call without a free slot fails fast with
     * PROVIDER_UNAVAILABLE.
     */
    @Min(1)
    @Max(1000)
    private int maxConcurrentCalls = 16;

    /**
     * Explicit cloud-usage authorization (M1.4, FR-MDL-013, AC-FR-MDL-013). False by default: every provider
     * call is refused with PROVIDER_DISABLED before it is attempted. Enabling it is a configuration change
     * ({@code rag.provider.cloud-enabled=true} or {@code RAG_PROVIDER_CLOUD_ENABLED=true}) and writes an AUDIT
     * entry to the log at startup.
     */
    private boolean cloudEnabled = false;

    /**
     * Provider budget control (M1.4): at most this many provider calls (query embeddings and generations,
     * all clients together) are admitted per UTC day; beyond it calls fail fast with PROVIDER_BUDGET_EXHAUSTED.
     */
    @Min(1)
    @Max(10_000_000)
    private int dailyCallBudget = 2_000;

    @AssertTrue(message = "rag.provider timeouts and open-duration must be between 100ms and 10m")
    public boolean isDurationsValid() {
        return within(generationTimeout) && within(queryEmbeddingTimeout) && within(openDuration);
    }

    private static boolean within(Duration d) {
        return d != null && d.compareTo(Duration.ofMillis(100)) >= 0 && d.compareTo(Duration.ofMinutes(10)) <= 0;
    }
}
