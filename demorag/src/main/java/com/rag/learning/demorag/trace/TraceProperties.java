package com.rag.learning.demorag.trace;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/** {@code rag.trace.*} (ADR-0006 §3–4). */
@Component
@ConfigurationProperties(prefix = "rag.trace")
@Validated
public class TraceProperties {

    /** Execution traces are written at all (FR-CHAT-009). */
    private boolean enabled = true;
    @NotNull
    private TraceCapture capture = TraceCapture.REDACTED;
    /** Traces older than this are purged (at least one hour; the database enforces the same floor). */
    @NotNull
    private Duration retention = Duration.ofDays(7);
    /** Share of requests traced; 1.0 traces every request (FR-CHAT-009). */
    @DecimalMin("0.0")
    @DecimalMax("1.0")
    private double sampleRate = 1.0;
    /** Traces waiting to be written; when full, new traces are dropped and counted, requests never block. */
    @Min(1)
    @Max(100_000)
    private int queueCapacity = 1000;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public TraceCapture getCapture() {
        return capture;
    }

    public void setCapture(TraceCapture capture) {
        this.capture = capture;
    }

    public Duration getRetention() {
        return retention;
    }

    public void setRetention(Duration retention) {
        this.retention = retention;
    }

    public double getSampleRate() {
        return sampleRate;
    }

    public void setSampleRate(double sampleRate) {
        this.sampleRate = sampleRate;
    }

    public int getQueueCapacity() {
        return queueCapacity;
    }

    public void setQueueCapacity(int queueCapacity) {
        this.queueCapacity = queueCapacity;
    }
}
