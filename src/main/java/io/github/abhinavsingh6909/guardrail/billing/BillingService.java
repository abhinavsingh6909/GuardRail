package io.github.abhinavsingh6909.guardrail.billing;

import io.github.abhinavsingh6909.guardrail.billing.BillingDtos.MonthlyUsage;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class BillingService {
    private final JdbcTemplate jdbc;

    public BillingService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public MonthlyUsage getMonthlyUsage(UUID organizationId) {
        // One SQL statement: all totals share the same committed snapshot.
        return jdbc.queryForObject(
                """
            WITH period AS (
                SELECT date_trunc('month', statement_timestamp() AT TIME ZONE 'UTC')::date AS month
            )
            SELECT p.month, o.monthly_budget_usd,
                   b.successful_requests, b.input_tokens, b.output_tokens, b.cost_usd,
                   r.reserved_usd
            FROM organizations o
            CROSS JOIN period p
            CROSS JOIN LATERAL (
                SELECT COUNT(*) AS successful_requests,
                       COALESCE(SUM(input_tokens), 0) AS input_tokens,
                       COALESCE(SUM(output_tokens), 0) AS output_tokens,
                       COALESCE(SUM(cost_usd), 0) AS cost_usd
                FROM billing_ledger
                WHERE organization_id = o.id AND billing_month = p.month
            ) b
            CROSS JOIN LATERAL (
                SELECT COALESCE(SUM(reserved_usd), 0) AS reserved_usd
                FROM budget_reservations
                WHERE organization_id = o.id AND billing_month = p.month
                  AND status = 'RESERVED'
            ) r
            WHERE o.id = ?
            """,
                (rs, rowNum) -> {
                    BigDecimal budget = rs.getBigDecimal("monthly_budget_usd").setScale(12);
                    BigDecimal cost = rs.getBigDecimal("cost_usd").setScale(12);
                    BigDecimal reserved = rs.getBigDecimal("reserved_usd").setScale(12);
                    BigDecimal remaining =
                            budget.subtract(cost)
                                    .subtract(reserved)
                                    .max(BigDecimal.ZERO)
                                    .setScale(12);
                    return new MonthlyUsage(
                            YearMonth.from(rs.getObject("month", LocalDate.class)).toString(),
                            "UTC",
                            rs.getLong("successful_requests"),
                            rs.getLong("input_tokens"),
                            rs.getLong("output_tokens"),
                            cost,
                            true,
                            budget,
                            reserved,
                            remaining);
                },
                organizationId);
    }
}
