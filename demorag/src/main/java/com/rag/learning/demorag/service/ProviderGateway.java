package com.rag.learning.demorag.service;

import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.config.ProviderProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

import java.io.InterruptedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Bounded provider calls for the query path (Batch 2B, PERF-004). Each call runs on a virtual thread and
 * the caller waits at most the configured timeout; a late call is cancelled (interrupted) and reported as
 * {@link RagErrorCode#PROVIDER_TIMEOUT}, so a request never waits much longer than the timeout. A simple
 * consecutive-failure circuit breaker protects the provider and the service: after
 * {@code rag.provider.failure-threshold} consecutive timeouts or provider failures, calls fail fast with
 * {@link RagErrorCode#PROVIDER_UNAVAILABLE} for {@code rag.provider.open-duration}; then one trial call is
 * let through (half-open), and a success closes the circuit. Embedding and generation share the breaker
 * (one provider). Validation of results is the caller's job and does not count as a provider failure.
 */
@Component
@Slf4j
public class ProviderGateway implements DisposableBean {

    private final ProviderProperties properties;
    private final Clock clock;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    private int consecutiveFailures;
    private Instant openUntil = Instant.MIN;
    private boolean trialInFlight;

    @org.springframework.beans.factory.annotation.Autowired
    public ProviderGateway(ProviderProperties properties) {
        this(properties, Clock.systemUTC());
    }

    ProviderGateway(ProviderProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Runs a provider call within {@code timeout}. Failures of the call itself are returned to the caller
     * as the {@link ExecutionException}'s cause wrapped in {@link ProviderFailure}; timeouts and an open
     * circuit are thrown as classified {@link RagPipelineException}s.
     */
    public <T> T call(String what, Duration timeout, Callable<T> call) throws ProviderFailure {
        admit(what);
        Future<T> future = executor.submit(call);
        try {
            T value = future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            recordSuccess();
            return value;
        } catch (TimeoutException e) {
            future.cancel(true);
            recordFailure();
            throw new RagPipelineException(RagErrorCode.PROVIDER_TIMEOUT,
                    "The " + what + " call did not complete within " + timeout.toMillis() + " ms.", e);
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new RagPipelineException(RagErrorCode.INTERNAL_ERROR, "The request was interrupted.", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            if (cause instanceof InterruptedIOException) {
                recordFailure();
                throw new RagPipelineException(RagErrorCode.PROVIDER_TIMEOUT, "The " + what + " call timed out.", cause);
            }
            recordFailure();
            throw new ProviderFailure(cause);
        }
    }

    /** A failure raised by the provider call itself; the caller classifies its cause. */
    public static class ProviderFailure extends Exception {
        public ProviderFailure(Throwable cause) {
            super(cause);
        }
    }

    private synchronized void admit(String what) {
        Instant now = clock.instant();
        if (now.isBefore(openUntil)) {
            throw new RagPipelineException(RagErrorCode.PROVIDER_UNAVAILABLE,
                    "The model provider is temporarily unavailable (circuit open); the " + what + " call was not attempted.");
        }
        if (consecutiveFailures >= properties.getFailureThreshold()) {
            if (trialInFlight) {
                throw new RagPipelineException(RagErrorCode.PROVIDER_UNAVAILABLE,
                        "The model provider is temporarily unavailable (circuit half-open); the " + what + " call was not attempted.");
            }
            trialInFlight = true;
        }
    }

    private synchronized void recordSuccess() {
        consecutiveFailures = 0;
        trialInFlight = false;
        openUntil = Instant.MIN;
    }

    private synchronized void recordFailure() {
        consecutiveFailures++;
        trialInFlight = false;
        if (consecutiveFailures >= properties.getFailureThreshold()) {
            openUntil = clock.instant().plus(properties.getOpenDuration());
            log.warn("Provider circuit opened after {} consecutive failures for {}", consecutiveFailures,
                    properties.getOpenDuration());
        }
    }

    /** Whether calls are currently rejected without reaching the provider. */
    public synchronized boolean circuitOpen() {
        return clock.instant().isBefore(openUntil);
    }

    @Override
    public void destroy() {
        executor.shutdownNow();
    }
}
