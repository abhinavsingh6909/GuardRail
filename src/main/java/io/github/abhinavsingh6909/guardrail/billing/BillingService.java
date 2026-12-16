
package io.github.abhinavsingh6909.guardrail.billing;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;

import io.github.abhinavsingh6909.guardrail.billing.BillingDtos.MonthlyUsage;
import io.github.abhinavsingh6909.guardrail.billing.PricingEngine.Charge;

@Service
public class BillingService {

    private final JdbcTemplate jdbc;

    public BillingService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void recordUsage(
            UUID requestId,
            TenantPrincipal principal,
            String provider,
            int inputTokens,
            int outputTokens,
            Charge charge) {

        jdbc.update("""
            INSERT INTO billing_ledger (
                request_id,
                organization_id,
                api_key_id,
                provider,
                input_tokens,
                output_tokens,
                input_price_per_million,
                output_price_per_million,
                cost_usd
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
            requestId,
            principal.organizationId(),
            principal.apiKeyId(),
            provider,
            inputTokens,
            outputTokens,
            charge.inputPricePerMillion(),
            charge.outputPricePerMillion(),
            charge.costUsd()
        );
    }

    public MonthlyUsage getMonthlyUsage(
            UUID organizationId) {

        YearMonth month = YearMonth.now(
            ZoneOffset.UTC
        );

        OffsetDateTime start = month
            .atDay(1)
            .atStartOfDay()
            .atOffset(ZoneOffset.UTC);

        OffsetDateTime end = month
            .plusMonths(1)
            .atDay(1)
            .atStartOfDay()
            .atOffset(ZoneOffset.UTC);

        return jdbc.queryForObject("""
            SELECT
                COUNT(*) AS successful_requests,
                COALESCE(SUM(input_tokens), 0)
                    AS input_tokens,
                COALESCE(SUM(output_tokens), 0)
                    AS output_tokens,
                COALESCE(SUM(cost_usd), 0)
                    AS cost_usd
            FROM billing_ledger
            WHERE organization_id = ?
              AND created_at >= ?
              AND created_at < ?
            """,
            (rs, rowNum) -> {

                BigDecimal cost = rs
                    .getBigDecimal("cost_usd")
                    .setScale(12);

                return new MonthlyUsage(
                    month.toString(),
                    "UTC",
                    rs.getLong("successful_requests"),
                    rs.getLong("input_tokens"),
                    rs.getLong("output_tokens"),
                    cost,
                    true
                );
            },
            organizationId,
            start,
            end
        );
    }
}
