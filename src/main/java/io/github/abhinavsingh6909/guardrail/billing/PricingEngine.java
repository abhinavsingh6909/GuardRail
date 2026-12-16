
package io.github.abhinavsingh6909.guardrail.billing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class PricingEngine {

    private static final BigDecimal MAX_PRICE =
        new BigDecimal("1000000");

    private final BigDecimal inputPrice;

    private final BigDecimal outputPrice;

    public PricingEngine(

            @Value("${guardrail.pricing.input-usd-per-million:1.000000}")
            BigDecimal inputPrice,

            @Value("${guardrail.pricing.output-usd-per-million:2.000000}")
            BigDecimal outputPrice) {

        this.inputPrice = validatePrice(inputPrice);
        this.outputPrice = validatePrice(outputPrice);
    }

    private BigDecimal validatePrice(BigDecimal price) {

        Objects.requireNonNull(price);

        if (price.signum() < 0
                || price.compareTo(MAX_PRICE) > 0) {

            throw new IllegalArgumentException(
                "Price must be between 0 and 1000000"
            );
        }

        try {

            return price.setScale(
                6,
                RoundingMode.UNNECESSARY
            );

        } catch (ArithmeticException e) {

            throw new IllegalArgumentException(
                "Price must have at most six fractional digits"
            );
        }
    }

    public Charge calculate(
            int inputTokens,
            int outputTokens) {

        if (inputTokens < 0 || outputTokens < 0) {

            throw new IllegalArgumentException(
                "Token counts cannot be negative"
            );
        }

        BigDecimal inputCost = inputPrice.multiply(
            BigDecimal.valueOf(inputTokens)
        );

        BigDecimal outputCost = outputPrice.multiply(
            BigDecimal.valueOf(outputTokens)
        );

        BigDecimal totalCost = inputCost
            .add(outputCost)
            .movePointLeft(6)
            .setScale(12, RoundingMode.UNNECESSARY);

        return new Charge(
            inputPrice,
            outputPrice,
            totalCost
        );
    }

    public record Charge(
        BigDecimal inputPricePerMillion,
        BigDecimal outputPricePerMillion,
        BigDecimal costUsd
    ) {
    }
}
