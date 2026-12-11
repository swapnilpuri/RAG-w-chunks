package com.rag.learning.demorag.service;

import com.rag.learning.demorag.api.RagErrorCode;
import com.rag.learning.demorag.api.RagPipelineException;
import com.rag.learning.demorag.config.ProviderProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provider resilience under concurrency (REV-B2B-05, PERF-004): half-open trials that are interrupted never
 * block the breaker, stale completions never change a newer state, every terminal path resolves its
 * admission, timed-out operations are cancelled, outstanding operations are bounded and shutdown is safe.
 * Coordination uses latches and a controllable clock; there are no timing-based assertions except the
 * classified timeout itself.
 */
@Timeout(30)
class ProviderGatewayTest {

    final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-10T00:00:00Z"));
    final ExecutorService callers = Executors.newCachedThreadPool();
    ProviderGateway gateway;

    final Clock clock = new Clock() {
        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    };

    ProviderGateway gateway(int failureThreshold, int maxConcurrent) {
        ProviderProperties p = new ProviderProperties();
        // M1.4 (FR-MDL-013): the operations here are test doubles; the gate itself is covered by
        // CloudProviderGateTest (setup change SA-M1.4-03).
        p.setCloudEnabled(true);
        p.setFailureThreshold(failureThreshold);
        p.setOpenDuration(Duration.ofSeconds(30));
        p.setMaxConcurrentCalls(maxConcurrent);
        gateway = new ProviderGateway(p, clock);
        return gateway;
    }

    @AfterEach
    void tearDown() {
        if (gateway != null) {
            gateway.destroy();
        }
        callers.shutdownNow();
    }

    static RagErrorCode code(Callable<?> call) {
        try {
            call.call();
        } catch (RagPipelineException e) {
            return e.code();
        } catch (ProviderGateway.ProviderFailure e) {
            return null; // a provider failure, classified by the caller
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        throw new AssertionError("expected a failure");
    }

    <T> T ok(Callable<T> provider) throws Exception {
        return gateway.call("test", Duration.ofSeconds(10), provider);
    }

    void fail() {
        assertThat(code(() -> ok(() -> {
            throw new IOException("provider down");
        }))).isNull();
    }

    void open(ProviderGateway g, int threshold) {
        for (int i = 0; i < threshold; i++) {
            fail();
        }
        assertThat(g.state()).isEqualTo(ProviderGateway.State.OPEN);
    }

    @Test
    void anInterruptedHalfOpenTrialDoesNotBlockTheBreaker() throws Exception {
        ProviderGateway g = gateway(1, 4);
        open(g, 1);
        now.set(now.get().plusSeconds(31));
        CountDownLatch trialStarted = new CountDownLatch(1);
        AtomicBoolean providerInterrupted = new AtomicBoolean();
        AtomicReference<Thread> trialCaller = new AtomicReference<>();
        Future<RagErrorCode> trial = callers.submit(() -> {
            trialCaller.set(Thread.currentThread());
            return code(() -> ok(() -> {
                trialStarted.countDown();
                try {
                    new CountDownLatch(1).await();
                } catch (InterruptedException e) {
                    providerInterrupted.set(true);
                    throw e;
                }
                return "never";
            }));
        });
        assertThat(trialStarted.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(g.state()).isEqualTo(ProviderGateway.State.HALF_OPEN);
        assertThat(code(() -> ok(() -> "concurrent"))).as("only one trial").isEqualTo(RagErrorCode.PROVIDER_UNAVAILABLE);

        trialCaller.get().interrupt();
        assertThat(trial.get(10, TimeUnit.SECONDS)).isEqualTo(RagErrorCode.INTERNAL_ERROR);
        awaitOutstanding(g, 0);
        assertThat(providerInterrupted).as("the abandoned operation was cancelled").isTrue();

        assertThat(g.state()).isEqualTo(ProviderGateway.State.HALF_OPEN);
        assertThat(ok(() -> "trial")).as("the next call becomes the trial").isEqualTo("trial");
        assertThat(g.state()).isEqualTo(ProviderGateway.State.CLOSED);
    }

    @Test
    void aStaleSuccessCannotCloseANewerOpenCircuit() throws Exception {
        ProviderGateway g = gateway(2, 4);
        CountDownLatch slowStarted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<String> slow = callers.submit(() -> ok(() -> {
            slowStarted.countDown();
            release.await();
            return "late success";
        }));
        assertThat(slowStarted.await(10, TimeUnit.SECONDS)).isTrue();
        open(g, 2);

        release.countDown();
        assertThat(slow.get(10, TimeUnit.SECONDS)).isEqualTo("late success");
        assertThat(g.state()).as("the stale success is ignored").isEqualTo(ProviderGateway.State.OPEN);
        assertThat(g.circuitOpen()).isTrue();
        assertThat(code(() -> ok(() -> "x"))).isEqualTo(RagErrorCode.PROVIDER_UNAVAILABLE);
    }

    @Test
    void aStaleFailureCannotReopenOrCountAgainstANewerClosedCircuit() throws Exception {
        ProviderGateway g = gateway(2, 4);
        CountDownLatch slowStarted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<RagErrorCode> slow = callers.submit(() -> code(() -> ok(() -> {
            slowStarted.countDown();
            release.await();
            throw new IOException("late failure");
        })));
        assertThat(slowStarted.await(10, TimeUnit.SECONDS)).isTrue();
        open(g, 2);
        now.set(now.get().plusSeconds(31));
        assertThat(ok(() -> "trial")).isEqualTo("trial");
        assertThat(g.state()).isEqualTo(ProviderGateway.State.CLOSED);

        release.countDown();
        assertThat(slow.get(10, TimeUnit.SECONDS)).isNull();
        fail(); // one fresh failure: with the stale one counted it would reach the threshold of 2
        assertThat(g.state()).isEqualTo(ProviderGateway.State.CLOSED);
    }

    @Test
    void aFailedTrialReopensAndConcurrentCallsDuringTheTrialFailFast() throws Exception {
        ProviderGateway g = gateway(1, 4);
        open(g, 1);
        now.set(now.get().plusSeconds(31));
        fail(); // the trial fails
        assertThat(g.state()).isEqualTo(ProviderGateway.State.OPEN);
        assertThat(code(() -> ok(() -> "x"))).isEqualTo(RagErrorCode.PROVIDER_UNAVAILABLE);
    }

    @Test
    void outstandingOperationsAreBoundedEvenWhenTheyIgnoreCancellation() throws Exception {
        ProviderGateway g = gateway(100, 2);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger started = new AtomicInteger();
        Callable<String> stubborn = () -> {
            started.incrementAndGet();
            while (true) {
                try {
                    if (release.await(10, TimeUnit.SECONDS)) {
                        return "finally";
                    }
                } catch (InterruptedException ignored) {
                    // a client that ignores cancellation
                }
            }
        };
        for (int i = 0; i < 2; i++) {
            assertThat(code(() -> g.call("slow", Duration.ofMillis(100), stubborn))).isEqualTo(RagErrorCode.PROVIDER_TIMEOUT);
        }
        assertThat(g.outstanding()).as("timed-out operations still hold their slots").isEqualTo(2);

        AtomicBoolean reached = new AtomicBoolean();
        assertThat(code(() -> ok(() -> {
            reached.set(true);
            return "x";
        }))).isEqualTo(RagErrorCode.PROVIDER_UNAVAILABLE);
        assertThat(reached).as("rejected before reaching the provider").isFalse();
        assertThat(started.get()).isEqualTo(2);

        release.countDown();
        awaitOutstanding(g, 0);
        assertThat(ok(() -> "after")).isEqualTo("after");
        assertThat(g.state()).as("a full gateway is not a provider failure").isEqualTo(ProviderGateway.State.CLOSED);
    }

    @Test
    void concurrentCallsWithinTheBoundAllComplete() throws Exception {
        ProviderGateway g = gateway(5, 8);
        CountDownLatch allIn = new CountDownLatch(8);
        CountDownLatch go = new CountDownLatch(1);
        java.util.List<Future<String>> results = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) {
            int n = i;
            results.add(callers.submit(() -> ok(() -> {
                allIn.countDown();
                go.await();
                return "r" + n;
            })));
        }
        assertThat(allIn.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(g.outstanding()).isEqualTo(8);
        assertThat(code(() -> ok(() -> "ninth"))).isEqualTo(RagErrorCode.PROVIDER_UNAVAILABLE);
        go.countDown();
        for (int i = 0; i < 8; i++) {
            assertThat(results.get(i).get(10, TimeUnit.SECONDS)).isEqualTo("r" + i);
        }
        awaitOutstanding(g, 0);
        assertThat(g.state()).isEqualTo(ProviderGateway.State.CLOSED);
    }

    @Test
    void aTimedOutOperationIsCancelledAndClassified() throws Exception {
        ProviderGateway g = gateway(5, 4);
        CountDownLatch interrupted = new CountDownLatch(1);
        assertThat(code(() -> g.call("generation", Duration.ofMillis(150), () -> {
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException e) {
                interrupted.countDown();
                throw e;
            }
            return "never";
        }))).isEqualTo(RagErrorCode.PROVIDER_TIMEOUT);
        assertThat(interrupted.await(10, TimeUnit.SECONDS)).as("cancelled with an interrupt").isTrue();
        awaitOutstanding(g, 0);
    }

    @Test
    void shutdownRejectsNewCallsAndReleasesRunningOnes() throws Exception {
        ProviderGateway g = gateway(5, 4);
        CountDownLatch started = new CountDownLatch(1);
        Future<RagErrorCode> running = callers.submit(() -> code(() -> ok(() -> {
            started.countDown();
            new CountDownLatch(1).await();
            return "never";
        })));
        assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();

        g.destroy();

        assertThat(running.get(10, TimeUnit.SECONDS)).isEqualTo(RagErrorCode.PROVIDER_UNAVAILABLE);
        AtomicBoolean reached = new AtomicBoolean();
        assertThat(code(() -> ok(() -> {
            reached.set(true);
            return "x";
        }))).isEqualTo(RagErrorCode.PROVIDER_UNAVAILABLE);
        assertThat(reached).isFalse();
        awaitOutstanding(g, 0);
    }

    @Test
    void everyOutcomePathLeavesNoAdmissionBehind() throws Exception {
        ProviderGateway g = gateway(4, 2);
        assertThat(ok(() -> "a")).isEqualTo("a");
        fail();
        assertThat(code(() -> g.call("t", Duration.ofMillis(100), () -> {
            Thread.sleep(5_000);
            return "late";
        }))).isEqualTo(RagErrorCode.PROVIDER_TIMEOUT);
        assertThat(code(() -> ok(() -> {
            throw new java.io.InterruptedIOException("client timeout");
        }))).isEqualTo(RagErrorCode.PROVIDER_TIMEOUT);
        assertThat(code(() -> ok(() -> {
            throw new AssertionError("an Error from the client");
        }))).isNull();
        awaitOutstanding(g, 0);
        // Four consecutive failures opened the circuit; after the open duration one trial closes it.
        assertThat(g.state()).isEqualTo(ProviderGateway.State.OPEN);
        now.set(now.get().plusSeconds(31));
        assertThat(ok(() -> "trial")).isEqualTo("trial");
        assertThat(g.state()).isEqualTo(ProviderGateway.State.CLOSED);
    }

    private static void awaitOutstanding(ProviderGateway g, int expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (g.outstanding() != expected && System.nanoTime() < deadline) {
            Thread.onSpinWait();
            Thread.sleep(5);
        }
        assertThat(g.outstanding()).isEqualTo(expected);
    }
}
