
package io.github.abhinavsingh6909.guardrail;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import io.github.abhinavsingh6909.guardrail.billing.PricingEngine;
import io.github.abhinavsingh6909.guardrail.billing.TokenEstimator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PricingEngineTest {

    private final TokenEstimator estimator =
        new TokenEstimator();

    private final PricingEngine pricing =
        new PricingEngine(
            new BigDecimal("1.000000"),
            new BigDecimal("2.000000")
        );

    @Test
    void tokenEstimationShouldUseUtf8Bytes() {

        assertThat(estimator.estimate(""))
            .isZero();

        assertThat(estimator.estimate("Hello"))
            .isEqualTo(2);

        assertThat(estimator.estimate("1234"))
            .isEqualTo(1);

        assertThat(estimator.estimate("12345"))
            .isEqualTo(2);

        assertThat(estimator.estimate("ééé"))
            .isEqualTo(2);
    }

    @Test
    void pricingShouldCalculateExactCost() {

        var charge = pricing.calculate(2, 8);

        assertThat(charge.costUsd())
            .isEqualByComparingTo(
                "0.000018000000"
            );

        assertThat(charge.costUsd().scale())
            .isEqualTo(12);
    }

    @Test
    void verySmallCostsShouldNotBeRoundedAway() {

        PricingEngine tinyPrice =
            new PricingEngine(
                new BigDecimal("0.000001"),
                BigDecimal.ZERO
            );

        assertThat(
            tinyPrice.calculate(1, 0).costUsd()
        ).isEqualByComparingTo(
            "0.000000000001"
        );
    }

    @Test
    void zeroPricesAndTokenCountsShouldBeSupported() {

        PricingEngine free =
            new PricingEngine(
                BigDecimal.ZERO,
                BigDecimal.ZERO
            );

        assertThat(
            free.calculate(100, 200).costUsd()
        ).isZero();

        assertThat(
            pricing.calculate(0, 0).costUsd()
        ).isZero();
    }

    @Test
    void negativeTokenCountsShouldBeRejected() {

        assertThatThrownBy(() ->
            pricing.calculate(-1, 10)
        ).isInstanceOf(
            IllegalArgumentException.class
        );

        assertThatThrownBy(() ->
            pricing.calculate(10, -1)
        ).isInstanceOf(
            IllegalArgumentException.class
        );
    }

    @Test
    void invalidPricesShouldBeRejected() {

        assertThatThrownBy(() ->
            new PricingEngine(
                new BigDecimal("-1"),
                BigDecimal.ONE
            )
        ).isInstanceOf(
            IllegalArgumentException.class
        );

        assertThatThrownBy(() ->
            new PricingEngine(
                BigDecimal.ONE,
                new BigDecimal("0.0000001")
            )
        ).isInstanceOf(
            IllegalArgumentException.class
        );

        assertThatThrownBy(() ->
            new PricingEngine(
                new BigDecimal("1000001"),
                BigDecimal.ONE
            )
        ).isInstanceOf(
            IllegalArgumentException.class
        );
    }

    @Test
    void largeTokenCountsShouldNotOverflow() {

        PricingEngine expensive =
            new PricingEngine(
                new BigDecimal("1000000"),
                new BigDecimal("1000000")
            );

        var charge = expensive.calculate(
            Integer.MAX_VALUE,
            Integer.MAX_VALUE
        );

        assertThat(charge.costUsd())
            .isEqualByComparingTo(
                "4294967294.000000000000"
            );
    }
}
