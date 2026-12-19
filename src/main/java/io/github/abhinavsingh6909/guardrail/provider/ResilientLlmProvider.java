package io.github.abhinavsingh6909.guardrail.provider;

import io.github.abhinavsingh6909.guardrail.exception.ProviderException;
import io.github.abhinavsingh6909.guardrail.exception.ProviderException.Reason;
import io.github.abhinavsingh6909.guardrail.provider.CircuitBreaker.Outcome;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Opt-in simulation-only router. Explicit simulated rejections are known not to incur a charge. Do
 * not reuse this failover policy for real providers without definitive non-chargeable rejection
 * semantics and reconciliation.
 */
public final class ResilientLlmProvider implements LlmProvider, AutoCloseable {
    private record Slot(SimulatedLlmProvider provider, String name, CircuitBreaker circuit) {}

    private final Slot primary;
    private final Slot fallback;
    private final long timeoutMillis;
    private final ThreadPoolExecutor executor;

    public ResilientLlmProvider(
            SimulatedLlmProvider primary,
            SimulatedLlmProvider fallback,
            long timeoutMillis,
            int threshold,
            long cooldownMillis,
            int workers) {
        if (timeoutMillis < 1 || timeoutMillis > 10_000 || workers < 1 || workers > 64) {
            throw new IllegalArgumentException("Invalid provider timeout or worker capacity");
        }
        this.primary =
                new Slot(
                        Objects.requireNonNull(primary),
                        "simulated",
                        new CircuitBreaker(threshold, cooldownMillis, System::nanoTime));
        this.fallback =
                new Slot(
                        Objects.requireNonNull(fallback),
                        "simulated-fallback",
                        new CircuitBreaker(threshold, cooldownMillis, System::nanoTime));
        this.timeoutMillis = timeoutMillis;
        AtomicInteger threadNumber = new AtomicInteger();
        // Bound both concurrently executing and waiting work. Timeout includes queue wait.
        this.executor =
                new ThreadPoolExecutor(
                        workers,
                        workers,
                        0,
                        TimeUnit.MILLISECONDS,
                        new ArrayBlockingQueue<>(workers),
                        task -> {
                            Thread thread =
                                    new Thread(
                                            task,
                                            "guardrail-provider-" + threadNumber.incrementAndGet());
                            thread.setDaemon(true);
                            return thread;
                        },
                        new ThreadPoolExecutor.AbortPolicy());
    }

    @Override
    public int maxOutputBytes(String prompt) {
        // One reservation and quota admission cover the most expensive successful route.
        return Math.max(
                primary.provider().maxOutputBytes(prompt),
                fallback.provider().maxOutputBytes(prompt));
    }

    // Keep the routed path non-cacheable: cache identity cannot safely assume
    // the winning provider before routing. Direct Day 11 caching is unchanged.
    @Override
    public String name() {
        return "simulated-router";
    }

    @Override
    public String generate(String prompt) {
        return generateResult(prompt).response();
    }

    @Override
    public ProviderResult generateResult(String prompt) {
        if (Thread.currentThread().isInterrupted()) {
            throw new ProviderException(Reason.INTERRUPTED);
        }
        Reason primaryReason;
        try {
            String response = attempt(primary, prompt);
            return new ProviderResult(response, primary.name(), 1, "SUCCESS");
        } catch (ProviderException rejection) {
            primaryReason = rejection.getReason();
            // Never retry timeout, cancellation, executor saturation or unexpected errors.
            if (primaryReason != Reason.UNAVAILABLE
                    && primaryReason != Reason.RATE_LIMITED
                    && primaryReason != Reason.CIRCUIT_OPEN) {
                throw rejection;
            }
        }
        if (Thread.currentThread().isInterrupted()) {
            throw new ProviderException(Reason.INTERRUPTED);
        }
        String response = attempt(fallback, prompt);
        int attempts = primaryReason == Reason.CIRCUIT_OPEN ? 1 : 2;
        return new ProviderResult(response, fallback.name(), attempts, primaryReason.name());
    }

    private String attempt(Slot slot, String prompt) {
        CircuitBreaker.Permit permit = slot.circuit().acquire();
        if (permit == null) {
            throw new ProviderException(Reason.CIRCUIT_OPEN);
        }
        Outcome outcome = Outcome.NEUTRAL;
        try {
            String response = execute(slot.provider(), prompt);
            outcome = Outcome.SUCCESS;
            return response;
        } catch (ProviderException failure) {
            if (failure.getReason() == Reason.UNAVAILABLE
                    || failure.getReason() == Reason.RATE_LIMITED
                    || failure.getReason() == Reason.TIMEOUT) {
                outcome = Outcome.FAILURE;
            }
            throw failure;
        } finally {
            slot.circuit().complete(permit, outcome);
        }
    }

    private String execute(SimulatedLlmProvider provider, String prompt) {
        FutureTask<String> task = new FutureTask<>(() -> provider.generate(prompt));
        try {
            executor.execute(task);
        } catch (RejectedExecutionException saturated) {
            throw new ProviderException(Reason.CAPACITY_EXHAUSTED);
        }
        try {
            return Objects.requireNonNull(task.get(timeoutMillis, TimeUnit.MILLISECONDS));
        } catch (TimeoutException timeout) {
            cancel(task);
            throw new ProviderException(Reason.TIMEOUT);
        } catch (InterruptedException interrupted) {
            cancel(task);
            Thread.currentThread().interrupt();
            throw new ProviderException(Reason.INTERRUPTED);
        } catch (CancellationException stopped) {
            throw new ProviderException(Reason.INTERRUPTED);
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof ProviderException rejection) {
                throw rejection;
            }
            // Unknown outcomes are not eligible for failover.
            throw new IllegalStateException(
                    "Unexpected provider execution failure", failed.getCause());
        }
    }

    private void cancel(FutureTask<String> task) {
        task.cancel(true);
        executor.remove(task); // A cancelled waiting task must not occupy queue capacity.
    }

    @Override
    public void close() {
        // Cancel waiting tasks so any caller waiting on one is also released.
        for (Runnable waiting : executor.shutdownNow()) {
            if (waiting instanceof FutureTask<?> task) {
                task.cancel(false);
            }
        }
    }
}
