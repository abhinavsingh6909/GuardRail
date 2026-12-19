package io.github.abhinavsingh6909.guardrail.provider;

import io.github.abhinavsingh6909.guardrail.exception.ProviderException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class SimulatedLlmProvider implements LlmProvider {
    private static final String PREFIX = "Simulated response for: ";
    private final SimulationMode mode;
    private final long delayMillis;

    public SimulatedLlmProvider(
            @Value("${guardrail.provider.mode:SUCCESS}") SimulationMode mode,
            @Value("${guardrail.provider.delay-ms:0}") long delayMillis) {
        if (delayMillis < 0 || delayMillis > 10000) {
            throw new IllegalArgumentException(
                    "Provider delay must be between 0 and 10000 milliseconds");
        }
        this.mode = Objects.requireNonNull(mode);
        this.delayMillis = delayMillis;
    }

    @Override
    public Optional<String> cacheNamespace() {
        // Failure simulations must not be masked by cached successful responses.
        return mode == SimulationMode.SUCCESS ? Optional.of("simulated-v1") : Optional.empty();
    }

    @Override
    public int maxOutputBytes(String prompt) {
        return (PREFIX + Objects.requireNonNull(prompt)).getBytes(StandardCharsets.UTF_8).length;
    }

    @Override
    public String generate(String prompt) {
        simulateLatency();
        return switch (mode) {
            case SUCCESS -> PREFIX + prompt;
            case RATE_LIMITED -> throw new ProviderException(ProviderException.Reason.RATE_LIMITED);
            case UNAVAILABLE -> throw new ProviderException(ProviderException.Reason.UNAVAILABLE);
        };
    }

    private void simulateLatency() {
        if (delayMillis == 0) {
            return;
        }
        try {
            Thread.sleep(delayMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ProviderException(ProviderException.Reason.INTERRUPTED);
        }
    }

    @Override
    public String name() {
        return "simulated";
    }
}
