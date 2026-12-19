package io.github.abhinavsingh6909.guardrail.provider;

import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** Local, generation-aware circuit; no lock is held during provider execution. */
final class CircuitBreaker {
    enum State {
        CLOSED,
        OPEN,
        HALF_OPEN
    }

    enum Outcome {
        SUCCESS,
        FAILURE,
        NEUTRAL
    }

    record Permit(long generation, boolean probe) {}

    private final int threshold;
    private final long cooldownNanos;
    private final LongSupplier clock;
    private State state = State.CLOSED;
    private int failures;
    private long openedAt;
    private long generation;

    CircuitBreaker(int threshold, long cooldownMillis, LongSupplier clock) {
        if (threshold < 1 || threshold > 100 || cooldownMillis < 1 || cooldownMillis > 300_000) {
            throw new IllegalArgumentException("Invalid circuit breaker configuration");
        }
        this.threshold = threshold;
        this.cooldownNanos = TimeUnit.MILLISECONDS.toNanos(cooldownMillis);
        this.clock = Objects.requireNonNull(clock);
    }

    synchronized Permit acquire() {
        if (state == State.CLOSED) {
            return new Permit(generation, false);
        }
        if (state == State.OPEN && clock.getAsLong() - openedAt >= cooldownNanos) {
            state = State.HALF_OPEN;
            generation++;
            return new Permit(generation, true);
        }
        return null;
    }

    synchronized void complete(Permit permit, Outcome outcome) {
        if (permit.generation() != generation) {
            // An old in-flight call must not overwrite a newer circuit state.
            return;
        }
        if (permit.probe()) {
            if (state != State.HALF_OPEN) {
                return;
            }
            if (outcome == Outcome.SUCCESS) {
                state = State.CLOSED;
                failures = 0;
                generation++;
            } else {
                // A failed or inconclusive probe does not establish recovery.
                open();
            }
        } else if (state == State.CLOSED) {
            if (outcome == Outcome.SUCCESS) {
                failures = 0;
            } else if (outcome == Outcome.FAILURE && ++failures >= threshold) {
                open();
            }
        }
    }

    private void open() {
        state = State.OPEN;
        openedAt = clock.getAsLong();
        failures = 0;
        generation++;
    }
}
