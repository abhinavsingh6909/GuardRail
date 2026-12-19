package io.github.abhinavsingh6909.guardrail.provider;

import static org.assertj.core.api.Assertions.*;

import io.github.abhinavsingh6909.guardrail.exception.ProviderException;
import io.github.abhinavsingh6909.guardrail.exception.ProviderException.Reason;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ResilientLlmProviderTest {
    private static SimulatedLlmProvider fake(SimulationMode mode, long delay, AtomicInteger calls) {
        return new SimulatedLlmProvider(mode, delay) {
            @Override
            public String generate(String prompt) {
                calls.incrementAndGet();
                return super.generate(prompt);
            }
        };
    }

    private static void expectReason(ResilientLlmProvider provider, Reason reason) {
        assertThatThrownBy(() -> provider.generateResult("Hello"))
                .isInstanceOfSatisfying(
                        ProviderException.class,
                        exception -> assertThat(exception.getReason()).isEqualTo(reason));
    }

    @Test
    void healthyPrimaryDoesNotCallFallback() {
        var primaryCalls = new AtomicInteger();
        var fallbackCalls = new AtomicInteger();
        try (var provider =
                new ResilientLlmProvider(
                        fake(SimulationMode.SUCCESS, 0, primaryCalls),
                        fake(SimulationMode.SUCCESS, 0, fallbackCalls),
                        1000,
                        2,
                        30000,
                        4)) {
            var result = provider.generateResult("Hello");
            assertThat(result.provider()).isEqualTo("simulated");
            assertThat(result.providerAttempts()).isEqualTo(1);
            assertThat(result.primaryOutcome()).isEqualTo("SUCCESS");
            assertThat(primaryCalls.get()).isEqualTo(1);
            assertThat(fallbackCalls.get()).isZero();
            assertThat(provider.cacheNamespace()).isEmpty();
        }
    }

    @Test
    void explicitOutageFallsBackThenOpenCircuitSkipsPrimaryAcrossRequests() {
        var primaryCalls = new AtomicInteger();
        var fallbackCalls = new AtomicInteger();
        try (var provider =
                new ResilientLlmProvider(
                        fake(SimulationMode.UNAVAILABLE, 0, primaryCalls),
                        fake(SimulationMode.SUCCESS, 0, fallbackCalls),
                        1000,
                        2,
                        30000,
                        4)) {
            for (int i = 0; i < 2; i++) {
                var result = provider.generateResult("Hello");
                assertThat(result.provider()).isEqualTo("simulated-fallback");
                assertThat(result.primaryOutcome()).isEqualTo("UNAVAILABLE");
                assertThat(result.providerAttempts()).isEqualTo(2);
            }
            var result = provider.generateResult("Hello");
            assertThat(result.primaryOutcome()).isEqualTo("CIRCUIT_OPEN");
            assertThat(result.providerAttempts()).isEqualTo(1);
            assertThat(primaryCalls.get()).isEqualTo(2);
            assertThat(fallbackCalls.get()).isEqualTo(3);
        }
    }

    @Test
    void rateLimitRejectionCanFailOverWithoutRetryingPrimary() {
        var primaryCalls = new AtomicInteger();
        try (var provider =
                new ResilientLlmProvider(
                        fake(SimulationMode.RATE_LIMITED, 0, primaryCalls),
                        new SimulatedLlmProvider(SimulationMode.SUCCESS, 0),
                        1000,
                        3,
                        30000,
                        4)) {
            assertThat(provider.generateResult("Hello").primaryOutcome()).isEqualTo("RATE_LIMITED");
            assertThat(primaryCalls.get()).isEqualTo(1);
        }
    }

    @Test
    void timeoutDoesNotFailOverForSameRequest() {
        var fallbackCalls = new AtomicInteger();
        try (var provider =
                new ResilientLlmProvider(
                        new SimulatedLlmProvider(SimulationMode.SUCCESS, 2000),
                        fake(SimulationMode.SUCCESS, 0, fallbackCalls),
                        100,
                        1,
                        30000,
                        4)) {
            expectReason(provider, Reason.TIMEOUT);
            assertThat(fallbackCalls.get()).isZero();
            var next = provider.generateResult("Hello");
            assertThat(next.primaryOutcome()).isEqualTo("CIRCUIT_OPEN");
            assertThat(next.providerAttempts()).isEqualTo(1);
            assertThat(fallbackCalls.get()).isEqualTo(1);
        }
    }

    @Test
    void bothFailingCircuitsEventuallyRejectWithoutCallingEitherProvider() {
        var primaryCalls = new AtomicInteger();
        var fallbackCalls = new AtomicInteger();
        try (var provider =
                new ResilientLlmProvider(
                        fake(SimulationMode.UNAVAILABLE, 0, primaryCalls),
                        fake(SimulationMode.UNAVAILABLE, 0, fallbackCalls),
                        1000,
                        1,
                        30000,
                        4)) {
            expectReason(provider, Reason.UNAVAILABLE);
            expectReason(provider, Reason.CIRCUIT_OPEN);
            assertThat(primaryCalls.get()).isEqualTo(1);
            assertThat(fallbackCalls.get()).isEqualTo(1);
        }
    }

    @Test
    void callerInterruptionDoesNotCallOrRetryProviders() {
        var primaryCalls = new AtomicInteger();
        var fallbackCalls = new AtomicInteger();
        try (var provider =
                new ResilientLlmProvider(
                        fake(SimulationMode.SUCCESS, 0, primaryCalls),
                        fake(SimulationMode.SUCCESS, 0, fallbackCalls),
                        1000,
                        3,
                        30000,
                        4)) {
            Thread.currentThread().interrupt();
            try {
                expectReason(provider, Reason.INTERRUPTED);
                assertThat(Thread.currentThread().isInterrupted()).isTrue();
            } finally {
                Thread.interrupted();
            }
            assertThat(primaryCalls.get()).isZero();
            assertThat(fallbackCalls.get()).isZero();
        }
    }

    @Test
    void unexpectedProviderFailureIsNotEligibleForFailover() {
        var fallbackCalls = new AtomicInteger();
        var primary =
                new SimulatedLlmProvider(SimulationMode.SUCCESS, 0) {
                    @Override
                    public String generate(String prompt) {
                        throw new IllegalStateException("unexpected");
                    }
                };
        try (var provider =
                new ResilientLlmProvider(
                        primary,
                        fake(SimulationMode.SUCCESS, 0, fallbackCalls),
                        1000,
                        3,
                        30000,
                        4)) {
            assertThatThrownBy(() -> provider.generateResult("Hello"))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(fallbackCalls.get()).isZero();
        }
    }

    @Test
    void reservationBoundCoversBothRoutesAndConfigurationIsValidated() {
        var fallback =
                new SimulatedLlmProvider(SimulationMode.SUCCESS, 0) {
                    @Override
                    public int maxOutputBytes(String prompt) {
                        return 250;
                    }
                };
        var primary = new SimulatedLlmProvider(SimulationMode.SUCCESS, 0);
        try (var provider = new ResilientLlmProvider(primary, fallback, 1000, 2, 30000, 4)) {
            assertThat(provider.maxOutputBytes("Hello")).isEqualTo(250);
        }
        assertThatThrownBy(() -> new ResilientLlmProvider(primary, fallback, 0, 2, 30000, 4))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ResilientLlmProvider(primary, fallback, 1000, 0, 30000, 4))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ResilientLlmProvider(primary, fallback, 1000, 2, 0, 4))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ResilientLlmProvider(primary, fallback, 1000, 2, 30000, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void interruptWhileWaitingCancelsWorkerAndDoesNotCallFallback() throws Exception {
        var entered = new CountDownLatch(1);
        var cancelled = new CountDownLatch(1);
        var fallbackCalls = new AtomicInteger();
        var primary =
                new SimulatedLlmProvider(SimulationMode.SUCCESS, 0) {
                    @Override
                    public String generate(String prompt) {
                        entered.countDown();
                        try {
                            Thread.sleep(9000);
                            return "unexpected";
                        } catch (InterruptedException interrupted) {
                            cancelled.countDown();
                            Thread.currentThread().interrupt();
                            throw new ProviderException(Reason.INTERRUPTED);
                        }
                    }
                };
        try (var provider =
                new ResilientLlmProvider(
                        primary,
                        fake(SimulationMode.SUCCESS, 0, fallbackCalls),
                        10000,
                        3,
                        30000,
                        4)) {
            var succeeded = new AtomicInteger();
            Thread caller =
                    new Thread(
                            () -> {
                                try {
                                    provider.generateResult("Hello");
                                } catch (ProviderException exception) {
                                    if (exception.getReason() == Reason.INTERRUPTED
                                            && Thread.currentThread().isInterrupted()) {
                                        succeeded.incrementAndGet();
                                    }
                                }
                            });
            caller.start();
            try {
                assertThat(entered.await(3, TimeUnit.SECONDS)).isTrue();
                caller.interrupt();
                caller.join(3000);
                assertThat(caller.isAlive()).isFalse();
                assertThat(cancelled.await(3, TimeUnit.SECONDS)).isTrue();
                assertThat(succeeded.get()).isEqualTo(1);
                assertThat(fallbackCalls.get()).isZero();
            } finally {
                caller.interrupt();
                caller.join(3000);
            }
        }
    }

    @Test
    void closedExecutorRejectsWithoutFailingOver() {
        var calls = new AtomicInteger();
        var provider =
                new ResilientLlmProvider(
                        fake(SimulationMode.SUCCESS, 0, calls),
                        fake(SimulationMode.SUCCESS, 0, calls),
                        1000,
                        3,
                        30000,
                        1);
        provider.close();
        expectReason(provider, Reason.CAPACITY_EXHAUSTED);
        assertThat(calls.get()).isZero();
    }

    @Test
    void recoveredPrimaryIsSelectedAfterCooldownProbe() throws Exception {
        var healthy = new AtomicBoolean(false);
        var primary =
                new SimulatedLlmProvider(SimulationMode.SUCCESS, 0) {
                    @Override
                    public String generate(String prompt) {
                        if (!healthy.get()) {
                            throw new ProviderException(Reason.UNAVAILABLE);
                        }
                        return super.generate(prompt);
                    }
                };
        try (var provider =
                new ResilientLlmProvider(
                        primary,
                        new SimulatedLlmProvider(SimulationMode.SUCCESS, 0),
                        1000,
                        1,
                        30,
                        4)) {
            assertThat(provider.generateResult("Hello").provider()).isEqualTo("simulated-fallback");
            healthy.set(true);
            Thread.sleep(100);
            assertThat(provider.generateResult("Hello").provider()).isEqualTo("simulated");
            assertThat(provider.generateResult("Hello").primaryOutcome()).isEqualTo("SUCCESS");
        }
    }

    @Test
    void fullWorkerAndQueueRejectWithoutFailingOver() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var fallbackCalls = new AtomicInteger();
        var primary =
                new SimulatedLlmProvider(SimulationMode.SUCCESS, 0) {
                    @Override
                    public String generate(String prompt) {
                        entered.countDown();
                        try {
                            release.await();
                            return super.generate(prompt);
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new ProviderException(Reason.INTERRUPTED);
                        }
                    }
                };
        try (var provider =
                new ResilientLlmProvider(
                        primary,
                        fake(SimulationMode.SUCCESS, 0, fallbackCalls),
                        10000,
                        3,
                        30000,
                        1)) {
            var successful = new AtomicInteger();
            Runnable call =
                    () -> {
                        if (provider.generateResult("Hello").provider().equals("simulated")) {
                            successful.incrementAndGet();
                        }
                    };
            Thread first = new Thread(call);
            Thread second = new Thread(call);
            first.start();
            try {
                assertThat(entered.await(3, TimeUnit.SECONDS)).isTrue();
                second.start();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                while (second.getState() != Thread.State.TIMED_WAITING
                        && System.nanoTime() < deadline) {
                    Thread.sleep(5);
                }
                assertThat(second.getState()).isEqualTo(Thread.State.TIMED_WAITING);
                expectReason(provider, Reason.CAPACITY_EXHAUSTED);
                assertThat(fallbackCalls.get()).isZero();
            } finally {
                release.countDown();
                first.join(3000);
                second.join(3000);
            }
            assertThat(successful.get()).isEqualTo(2);
        }
    }
}
