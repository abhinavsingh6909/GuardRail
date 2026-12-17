package io.github.abhinavsingh6909.guardrail.billing;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

import org.springframework.stereotype.Component;

@Component
public class TokenEstimator {
    public int estimate(String text) {
        return estimateBytes(Objects.requireNonNull(text)
            .getBytes(StandardCharsets.UTF_8).length);
    }

    public int estimateBytes(int bytes) {
        if (bytes < 0) {
            throw new IllegalArgumentException("Byte count cannot be negative");
        }
        return bytes / 4 + (bytes % 4 == 0 ? 0 : 1);
    }
}
