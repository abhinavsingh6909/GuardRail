package io.github.abhinavsingh6909.guardrail.billing;

import io.github.abhinavsingh6909.guardrail.billing.PricingEngine.Charge;
import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BudgetService {

    private final JdbcTemplate jdbc;

    public BudgetService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Every financial mutation locks the same organization row first.
    private BigDecimal lockOrganization(UUID organizationId) {
        return jdbc.queryForObject(
                """
            SELECT monthly_budget_usd
            FROM organizations
            WHERE id = ?
            FOR UPDATE
            """,
                BigDecimal.class,
                organizationId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void reserve(UUID requestId, TenantPrincipal principal, BigDecimal amount) {
        amount = amount.setScale(12, RoundingMode.UNNECESSARY);
        if (amount.signum() < 0) {
            throw new InvalidReservationException();
        }

        UUID organizationId = principal.organizationId();
        BigDecimal budget = lockOrganization(organizationId);

        // Take the month after acquiring the lock, using the database clock.
        LocalDate month =
                jdbc.queryForObject(
                        """
            SELECT date_trunc('month', clock_timestamp() AT TIME ZONE 'UTC')::date
            """,
                        (rs, rowNum) -> rs.getObject(1, LocalDate.class));

        // This statement runs after the lock was acquired, so READ COMMITTED
        // sees the previous holder's committed ledger and reservation changes.
        BigDecimal committedAndReserved =
                jdbc.queryForObject(
                        """
            SELECT
                (SELECT COALESCE(SUM(cost_usd), 0) FROM billing_ledger
                 WHERE organization_id = ? AND billing_month = ?)
                +
                (SELECT COALESCE(SUM(reserved_usd), 0) FROM budget_reservations
                 WHERE organization_id = ? AND billing_month = ?
                   AND status = 'RESERVED')
            """,
                        BigDecimal.class,
                        organizationId,
                        month,
                        organizationId,
                        month);

        if (committedAndReserved.add(amount).compareTo(budget) > 0) {
            throw new BudgetExceededException();
        }

        jdbc.update(
                """
            INSERT INTO budget_reservations
                (request_id, organization_id, api_key_id, billing_month, reserved_usd)
            VALUES (?, ?, ?, ?, ?)
            """,
                requestId,
                organizationId,
                principal.apiKeyId(),
                month,
                amount);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void settle(
            UUID requestId,
            TenantPrincipal principal,
            String provider,
            int inputTokens,
            int outputTokens,
            Charge charge) {
        lockOrganization(principal.organizationId());

        Reservation reservation =
                jdbc
                        .query(
                                """
            SELECT billing_month, reserved_usd
            FROM budget_reservations
            WHERE request_id = ? AND organization_id = ? AND api_key_id = ?
              AND status = 'RESERVED'
            """,
                                (rs, rowNum) ->
                                        new Reservation(
                                                rs.getObject("billing_month", LocalDate.class),
                                                rs.getBigDecimal("reserved_usd")),
                                requestId,
                                principal.organizationId(),
                                principal.apiKeyId())
                        .stream()
                        .findFirst()
                        .orElseThrow(InvalidReservationException::new);

        if (charge.costUsd().signum() < 0 || charge.costUsd().compareTo(reservation.amount()) > 0) {
            throw new InvalidReservationException();
        }

        // This state change and the ledger insert commit or roll back together.
        int updated =
                jdbc.update(
                        """
            UPDATE budget_reservations
            SET status = 'SETTLED', completed_at = clock_timestamp()
            WHERE request_id = ? AND organization_id = ? AND api_key_id = ?
              AND status = 'RESERVED'
            """,
                        requestId,
                        principal.organizationId(),
                        principal.apiKeyId());
        if (updated != 1) {
            throw new InvalidReservationException();
        }

        jdbc.update(
                """
            INSERT INTO billing_ledger (
                request_id, organization_id, api_key_id, provider,
                input_tokens, output_tokens, input_price_per_million,
                output_price_per_million, cost_usd, billing_month
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """,
                requestId,
                principal.organizationId(),
                principal.apiKeyId(),
                provider,
                inputTokens,
                outputTokens,
                charge.inputPricePerMillion(),
                charge.outputPricePerMillion(),
                charge.costUsd(),
                reservation.month());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void release(UUID requestId, TenantPrincipal principal) {
        lockOrganization(principal.organizationId());

        // Idempotent: never undo a settled charge or another key's reservation.
        jdbc.update(
                """
            UPDATE budget_reservations
            SET status = 'RELEASED', completed_at = clock_timestamp()
            WHERE request_id = ? AND organization_id = ? AND api_key_id = ?
              AND status = 'RESERVED'
            """,
                requestId,
                principal.organizationId(),
                principal.apiKeyId());
    }

    private record Reservation(LocalDate month, BigDecimal amount) {}

    public static class BudgetExceededException extends RuntimeException {}

    public static class InvalidReservationException extends RuntimeException {}
}
