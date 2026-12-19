package io.github.abhinavsingh6909.guardrail.billing;

import java.math.BigDecimal;

public final class BillingDtos {
    private BillingDtos() {}

    public record ChatUsage(
            int inputTokens, int outputTokens, BigDecimal costUsd, boolean estimated) {}

    public record MonthlyUsage(
            String month,
            String timezone,
            long successfulRequests,
            long inputTokens,
            long outputTokens,
            BigDecimal costUsd,
            boolean estimated,
            BigDecimal monthlyBudgetUsd,
            BigDecimal reservedUsd,
            BigDecimal remainingUsd) {}
}
