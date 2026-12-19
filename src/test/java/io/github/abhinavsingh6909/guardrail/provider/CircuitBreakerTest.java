package io.github.abhinavsingh6909.guardrail.provider;

import static io.github.abhinavsingh6909.guardrail.provider.CircuitBreaker.Outcome.*;
import static org.assertj.core.api.Assertions.*;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class CircuitBreakerTest {
    private final AtomicLong now = new AtomicLong();
    private final CircuitBreaker circuit = new CircuitBreaker(2, 100, now::get);

    private void complete(CircuitBreaker.Outcome outcome) {
        var permit = circuit.acquire();
        assertThat(permit).isNotNull();
        circuit.complete(permit, outcome);
    }

    @Test
    void successiveFailuresOpenCircuitAndSuccessResetsCount() {
        complete(FAILURE);
        complete(SUCCESS);
        complete(FAILURE);
        complete(FAILURE);
        assertThat(circuit.acquire()).isNull();
    }

    @Test
    void onlyOneRecoveryProbeIsAdmittedAndSuccessClosesCircuit() {
        complete(FAILURE);
        complete(FAILURE);
        now.addAndGet(TimeUnit.MILLISECONDS.toNanos(100));
        var probe = circuit.acquire();
        assertThat(probe).isNotNull();
        assertThat(probe.probe()).isTrue();
        assertThat(circuit.acquire()).isNull();
        circuit.complete(probe, SUCCESS);
        assertThat(circuit.acquire().probe()).isFalse();
    }

    @Test
    void failedOrInconclusiveProbeRestartsCooldown() {
        complete(FAILURE);
        complete(FAILURE);
        now.addAndGet(TimeUnit.MILLISECONDS.toNanos(100));
        circuit.complete(circuit.acquire(), FAILURE);
        assertThat(circuit.acquire()).isNull();
        now.addAndGet(TimeUnit.MILLISECONDS.toNanos(100));
        circuit.complete(circuit.acquire(), NEUTRAL);
        assertThat(circuit.acquire()).isNull();
        now.addAndGet(TimeUnit.MILLISECONDS.toNanos(100));
        assertThat(circuit.acquire().probe()).isTrue();
    }

    @Test
    void staleCompletionCannotCloseNewCircuitGeneration() {
        var old = circuit.acquire();
        complete(FAILURE);
        complete(FAILURE);
        now.addAndGet(TimeUnit.MILLISECONDS.toNanos(100));
        var probe = circuit.acquire();
        circuit.complete(old, SUCCESS);
        assertThat(circuit.acquire()).isNull();
        circuit.complete(probe, SUCCESS);
        assertThat(circuit.acquire()).isNotNull();
    }
}
