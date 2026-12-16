
package io.github.abhinavsingh6909.guardrail.billing;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

import org.springframework.stereotype.Component;

@Component
public class TokenEstimator {

    public int estimate(String text) {

        Objects.requireNonNull(text);

        int bytes = text.getBytes(
            StandardCharsets.UTF_8
        ).length;

        return bytes / 4
            + (bytes % 4 == 0 ? 0 : 1);
    }
}
