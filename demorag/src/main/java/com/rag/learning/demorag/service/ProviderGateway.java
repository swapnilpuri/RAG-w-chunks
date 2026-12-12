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
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bounded provider calls for the query path (Batch 2B, PERF-004; concurrency-safe since REV-B2B-05).
 *
 * <p><b>Timeouts.</b> Each call runs on its own virtual thread and the caller waits at most the configured
 * timeout. A late call is cancelled (its thread is interrupted, which stops an interruptible client) and
 * reported as {@link RagErrorCode#PROVIDER_TIMEOUT}.
 *
 * <p><b>Bounded concurrency.</b> At most {@code rag.provider.max-concurrent-calls} provider operations are
 * outstanding at any time. A slot is taken before the operation is submitted and released only when the
 * operation's thread has actually finished, not when its caller stopped waiting, so operations that ignore
 * cancellation can never accumulate without bound. A call that finds no free slot fails fast with
 * {@link RagErrorCode#PROVIDER_UNAVAILABLE}, without reaching the provider and without counting as a provider
 * failure.
 *
 * <p><b>Circuit breaker</b> (CLOSED, OPEN, HALF_OPEN), shared by embedding and generation (one provider):
 * <ul>
 *   <li>CLOSED: calls pass; {@code rag.provider.failure-threshold} consecutive timeouts or provider failures
 *       open the circuit for {@code rag.provider.open-duration}; a success resets the count.</li>
 *   <li>OPEN: calls fail fast with PROVIDER_UNAVAILABLE. After the open duration the next call is admitted
 *       as the single trial (HALF_OPEN); concurrent calls still fail fast.</li>
 *   <li>HALF_OPEN: the trial's success closes the circuit, its failure re-opens it. A trial that ends
 *       without an outcome (its caller was interrupted, the executor shut down) releases the trial slot, so
 *       the next call becomes the trial; the breaker can never stay blocked by a lost trial.</li>
 * </ul>
 * Every admission returns a permit stamped with the breaker's <em>epoch</em>, which advances on every state
 * change. An outcome is applied only if its permit's epoch is still current: a slow call admitted before the
 * circuit opened cannot close (or re-count) a newer open circuit when it finally completes. Every terminal
 * path (success, failure, timeout, interruption, rejection, shutdown) resolves its permit exactly once.
 *
 * <p><b>Shutdown.</b> {@link #destroy()} rejects new calls with PROVIDER_UNAVAILABLE and interrupts running
 * operations; their callers get a classified error, never a hang.
 *
 * <p>Validation of results is the caller's job and does not count as a provider failure.
 */
@Component
@Slf4j
public class ProviderGateway implements DisposableBean {

    enum State {
        CLOSED,
        OPEN,
        HALF_OPEN
    }

    /** An admission: the epoch it was granted in and whether it is the half-open trial. */
    record Permit(long epoch, boolean trial) {
    }

    private final ProviderProperties properties;
    private final Clock clock;
    private final ExecutorService executor;
    private final Semaphore slots;
    private final int maxConcurrentCalls;

    private State state = State.CLOSED;
    private long epoch;
    private int consecutiveFailures;
    private Instant openUntil = Instant.MIN;
    private boolean trialInFlight;
    private volatile boolean shutdown;

    /** Provider calls admitted on {@link #budgetDay} (UTC), for the daily provider budget (M1.4). */
    private java.time.LocalDate budgetDay;
    private int callsToday;

    @org.springframework.beans.factory.annotation.Autowired
    public ProviderGateway(ProviderProperties properties) {
        this(properties, Clock.systemUTC());
        if (properties.isCloudEnabled()) {
            log.warn("AUDIT cloud-provider-usage ENABLED by configuration (rag.provider.cloud-enabled=true): query "
                    + "embeddings and generations may call the external model provider; daily provider call budget {}",
                    properties.getDailyCallBudget());
        } else {
            log.info("Cloud provider calls are disabled (rag.provider.cloud-enabled=false): every provider call is "
                    + "refused with PROVIDER_DISABLED");
        }
    }

    ProviderGateway(ProviderProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
        this.maxConcurrentCalls = properties.getMaxConcurrentCalls();
        this.slots = new Semaphore(maxConcurrentCalls);
        ThreadFactory factory = Thread.ofVirtual().name("provider-call-", 0).factory();
        this.executor = Executors.newThreadPerTaskExecutor(factory);
    }

    /**
     * Runs a provider call within {@code timeout}. Failures of the call itself are returned to the caller
     * as the {@link ExecutionException}'s cause wrapped in {@link ProviderFailure}; timeouts, an open
     * circuit, a full gateway and shutdown are thrown as classified {@link RagPipelineException}s.
     */
    public <T> T call(String what, Duration timeout, Callable<T> call) throws ProviderFailure {
        if (!properties.isCloudEnabled()) {
            // M1.4 (FR-MDL-013): refused before any slot, circuit or budget state is touched.
            throw new RagPipelineException(RagErrorCode.PROVIDER_DISABLED,
                    "The " + what + " call was refused: rag.provider.cloud-enabled is false.");
        }
        if (shutdown) {
            throw unavailable("the service is shutting down", what);
        }
        if (!slots.tryAcquire()) {
            throw unavailable("too many concurrent provider calls (limit " + maxConcurrentCalls + ")", what);
        }
        Permit permit;
        try {
            // Charged before admission: a call refused by an open circuit still counts (conservative).
            chargeDailyBudget(what);
            permit = admit(what);
        } catch (RuntimeException e) {
            slots.release();
            throw e;
        }
        boolean resolved = false;
        // Exactly one side releases the slot: the operation when it ran (after it ended), or the caller when
        // the operation was cancelled before it started and so will never run.
        AtomicBoolean claimed = new AtomicBoolean();
        Future<T> future;
        try {
            future = executor.submit(() -> {
                if (!claimed.compareAndSet(false, true)) {
                    return null; // cancelled before it started; the caller released the slot
                }
                try {
                    return call.call();
                } finally {
                    slots.release(); // only when the operation itself has ended
                }
            });
        } catch (RejectedExecutionException e) {
            slots.release();
            release(permit);
            throw unavailable("the service is shutting down", what);
        }
        try {
            T value = future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            recordSuccess(permit);
            resolved = true;
            return value;
        } catch (TimeoutException e) {
            cancel(future, claimed);
            recordFailure(permit);
            resolved = true;
            throw new RagPipelineException(RagErrorCode.PROVIDER_TIMEOUT,
                    "The " + what + " call did not complete within " + timeout.toMillis() + " ms.", e);
        } catch (InterruptedException e) {
            // The caller stopped waiting; the provider's health is unknown: no outcome, the permit is released.
            cancel(future, claimed);
            release(permit);
            resolved = true;
            Thread.currentThread().interrupt();
            throw new RagPipelineException(RagErrorCode.INTERNAL_ERROR, "The request was interrupted.", e);
        } catch (CancellationException e) {
            // Cancelled by shutdown.
            cancel(future, claimed);
            release(permit);
            resolved = true;
            throw unavailable("the service is shutting down", what);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            recordFailure(permit);
            resolved = true;
            if (cause instanceof InterruptedIOException) {
                throw new RagPipelineException(RagErrorCode.PROVIDER_TIMEOUT, "The " + what + " call timed out.", cause);
            }
            if (shutdown && cause instanceof InterruptedException) {
                throw unavailable("the service is shutting down", what);
            }
            throw new ProviderFailure(cause);
        } finally {
            if (!resolved) {
                // An unexpected throwable (for example an Error while waiting): never leave the trial slot taken.
                cancel(future, claimed);
                release(permit);
            }
        }
    }

    /** Cancels (interrupts) the operation; releases its slot here if it had not started yet. */
    private void cancel(Future<?> future, AtomicBoolean claimed) {
        future.cancel(true);
        if (claimed.compareAndSet(false, true)) {
            slots.release();
        }
    }

    private static RagPipelineException unavailable(String reason, String what) {
        return new RagPipelineException(RagErrorCode.PROVIDER_UNAVAILABLE,
                "The model provider is temporarily unavailable (" + reason + "); the " + what + " call was not attempted.");
    }

    /** A failure raised by the provider call itself; the caller classifies its cause. */
    /**
     * Admits one provider call against the UTC-day budget or refuses it (M1.4, provider budget control). The
     * budget day only moves forward: a clock that steps back across 00:00 UTC keeps counting in the latest day
     * (REV-G1-04). The counter is process-local; see docs/milestones/M1.4/README.md §9 for its limits.
     */
    private synchronized void chargeDailyBudget(String what) {
        java.time.LocalDate today = java.time.LocalDate.ofInstant(clock.instant(), java.time.ZoneOffset.UTC);
        if (budgetDay == null || today.isAfter(budgetDay)) {
            budgetDay = today;
            callsToday = 0;
        }
        if (callsToday >= properties.getDailyCallBudget()) {
            throw new RagPipelineException(RagErrorCode.PROVIDER_BUDGET_EXHAUSTED, "The " + what
                    + " call was refused: the daily provider call budget of " + properties.getDailyCallBudget()
                    + " is exhausted until 00:00 UTC.");
        }
        callsToday++;
    }

    public static class ProviderFailure extends Exception {
        public ProviderFailure(Throwable cause) {
            super(cause);
        }
    }

    synchronized Permit admit(String what) {
        switch (state) {
            case CLOSED -> {
                return new Permit(epoch, false);
            }
            case OPEN -> {
                if (clock.instant().isBefore(openUntil)) {
                    throw unavailable("circuit open", what);
                }
                transition(State.HALF_OPEN);
                trialInFlight = true;
                return new Permit(epoch, true);
            }
            case HALF_OPEN -> {
                if (trialInFlight) {
                    throw unavailable("circuit half-open, trial in progress", what);
                }
                trialInFlight = true;
                return new Permit(epoch, true);
            }
            default -> throw new IllegalStateException(state.name());
        }
    }

    synchronized void recordSuccess(Permit permit) {
        if (permit.epoch() != epoch) {
            return; // stale: the breaker changed state after this call was admitted
        }
        if (state == State.HALF_OPEN && permit.trial()) {
            trialInFlight = false;
            consecutiveFailures = 0;
            transition(State.CLOSED);
            log.info("Provider circuit closed after a successful trial call");
        } else if (state == State.CLOSED) {
            consecutiveFailures = 0;
        }
    }

    synchronized void recordFailure(Permit permit) {
        if (permit.epoch() != epoch) {
            return; // stale
        }
        if (state == State.HALF_OPEN && permit.trial()) {
            trialInFlight = false;
            open();
        } else if (state == State.CLOSED) {
            consecutiveFailures++;
            if (consecutiveFailures >= properties.getFailureThreshold()) {
                open();
            }
        }
    }

    /** Ends an admission without an outcome (interruption, shutdown): frees the trial slot if it held it. */
    synchronized void release(Permit permit) {
        if (permit.trial() && permit.epoch() == epoch && state == State.HALF_OPEN) {
            trialInFlight = false;
        }
    }

    private void open() {
        openUntil = clock.instant().plus(properties.getOpenDuration());
        transition(State.OPEN);
        log.warn("Provider circuit opened after {} consecutive failure(s) for {}", Math.max(1, consecutiveFailures),
                properties.getOpenDuration());
    }

    private void transition(State next) {
        state = next;
        epoch++;
    }

    /** Whether calls are currently rejected without reaching the provider. */
    public synchronized boolean circuitOpen() {
        return state == State.OPEN && clock.instant().isBefore(openUntil);
    }

    synchronized State state() {
        return state;
    }

    /** Provider operations whose threads have not finished yet (bounded by max-concurrent-calls). */
    int outstanding() {
        return maxConcurrentCalls - slots.availablePermits();
    }

    @Override
    public void destroy() {
        shutdown = true;
        executor.shutdownNow();
    }
}
