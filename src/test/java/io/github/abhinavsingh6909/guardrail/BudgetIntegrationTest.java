package io.github.abhinavsingh6909.guardrail;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.github.abhinavsingh6909.guardrail.billing.BillingService;
import io.github.abhinavsingh6909.guardrail.billing.BudgetService;
import io.github.abhinavsingh6909.guardrail.billing.PricingEngine;
import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.KeyIssued;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OnboardRequest;
import io.github.abhinavsingh6909.guardrail.tenant.TenantService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
        properties = {
            "guardrail.provider.mode=SUCCESS",
            "guardrail.provider.delay-ms=150",
            "guardrail.pricing.input-usd-per-million=1.000000",
            "guardrail.pricing.output-usd-per-million=2.000000"
        })
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class BudgetIntegrationTest {
    private static final BigDecimal HELLO_COST = new BigDecimal("0.000018000000");
    @Autowired private MockMvc mockMvc;
    @Autowired private TenantService tenantService;
    @Autowired private BudgetService budgetService;
    @Autowired private BillingService billingService;
    @Autowired private PricingEngine pricing;
    @Autowired private JdbcTemplate jdbc;

    private KeyIssued tenant(String name, String budget) {
        return tenantService.onboard(new OnboardRequest(name, new BigDecimal(budget)));
    }

    private TenantPrincipal principal(KeyIssued key) {
        return new TenantPrincipal(key.organizationId(), key.apiKeyId());
    }

    private int chat(String apiKey) throws Exception {
        return mockMvc.perform(
                        post("/api/v1/chat")
                                .header("X-API-Key", apiKey)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"prompt\":\"Hello\"}"))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private String state(UUID requestId) {
        return jdbc.queryForObject(
                "SELECT status FROM budget_reservations WHERE request_id = ?",
                String.class,
                requestId);
    }

    private long ledgerCount(UUID organizationId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM billing_ledger WHERE organization_id = ?",
                Long.class,
                organizationId);
    }

    private long reservationCount(UUID organizationId, String status) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM budget_reservations WHERE organization_id = ? AND status = ?",
                Long.class,
                organizationId,
                status);
    }

    private LocalDate currentMonth() {
        return jdbc.queryForObject(
                "SELECT date_trunc('month', clock_timestamp() AT TIME ZONE 'UTC')::date",
                (rs, rowNum) -> rs.getObject(1, LocalDate.class));
    }

    @Test
    void exactBudgetShouldBeAcceptedAndFurtherChatRejected() throws Exception {
        var tenant = tenant("Exact Budget", "0.000018");
        assertThat(chat(tenant.apiKey())).isEqualTo(200);
        mockMvc.perform(
                        post("/api/v1/chat")
                                .header("X-API-Key", tenant.apiKey())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"prompt\":\"Hello\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("BUDGET_EXCEEDED"));
        var usage = billingService.getMonthlyUsage(tenant.organizationId());
        assertThat(usage.costUsd()).isEqualByComparingTo(HELLO_COST);
        assertThat(usage.reservedUsd()).isZero();
        assertThat(usage.remainingUsd()).isZero();
        assertThat(ledgerCount(tenant.organizationId())).isEqualTo(1);
        assertThat(reservationCount(tenant.organizationId(), "SETTLED")).isEqualTo(1);
        assertThat(reservationCount(tenant.organizationId(), "RESERVED")).isZero();
        assertThat(reservationCount(tenant.organizationId(), "RELEASED")).isZero();
        mockMvc.perform(get("/api/v1/usage").header("X-API-Key", tenant.apiKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyBudgetUsd").value(0.000018))
                .andExpect(jsonPath("$.reservedUsd").value(0.0))
                .andExpect(jsonPath("$.remainingUsd").value(0.0));
    }

    @Test
    void twentyConcurrentRequestsAcrossTwoKeysMustNotOverspend() throws Exception {
        var first = tenant("Concurrent Budget", "0.000090");
        var second =
                tenantService.createKey(
                        new TenantPrincipal(first.organizationId(), first.apiKeyId()),
                        "second-key");
        var pool = Executors.newFixedThreadPool(20);
        var ready = new CountDownLatch(20);
        var start = new CountDownLatch(1);
        var futures = new ArrayList<Future<Integer>>();
        var statuses = new ArrayList<Integer>();
        try {
            for (int i = 0; i < 20; i++) {
                String key = (i % 2 == 0) ? first.apiKey() : second.apiKey();
                futures.add(
                        pool.submit(
                                () -> {
                                    ready.countDown();
                                    if (!start.await(10, TimeUnit.SECONDS)) {
                                        throw new IllegalStateException("Start gate timed out");
                                    }
                                    return chat(key);
                                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(30, TimeUnit.SECONDS));
            }
        } finally {
            start.countDown();
            pool.shutdownNow();
            pool.awaitTermination(10, TimeUnit.SECONDS);
        }
        assertThat(statuses).allMatch(s -> s == 200 || s == 429);
        assertThat(statuses.stream().filter(s -> s == 200).count()).isEqualTo(5);
        assertThat(statuses.stream().filter(s -> s == 429).count()).isEqualTo(15);
        var usage = billingService.getMonthlyUsage(first.organizationId());
        assertThat(usage.successfulRequests()).isEqualTo(5);
        assertThat(usage.costUsd()).isEqualByComparingTo("0.000090000000");
        assertThat(usage.reservedUsd()).isZero();
        assertThat(usage.remainingUsd()).isZero();
        assertThat(ledgerCount(first.organizationId())).isEqualTo(5);
        assertThat(reservationCount(first.organizationId(), "SETTLED")).isEqualTo(5);
        assertThat(reservationCount(first.organizationId(), "RESERVED")).isZero();
        assertThat(reservationCount(first.organizationId(), "RELEASED")).isZero();
    }

    @Test
    void pendingReservationBlocksOtherRequestsAndReleaseRestoresBudget() {
        var tenant = tenant("Pending Budget", "0.000018");
        var p = principal(tenant);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        budgetService.reserve(first, p, HELLO_COST);
        var pending = billingService.getMonthlyUsage(tenant.organizationId());
        assertThat(pending.reservedUsd()).isEqualByComparingTo(HELLO_COST);
        assertThat(pending.remainingUsd()).isZero();
        assertThatThrownBy(() -> budgetService.reserve(second, p, HELLO_COST))
                .isInstanceOf(BudgetService.BudgetExceededException.class);
        budgetService.release(first, p);
        budgetService.release(first, p);
        assertThat(state(first)).isEqualTo("RELEASED");
        assertThat(billingService.getMonthlyUsage(tenant.organizationId()).remainingUsd())
                .isEqualByComparingTo(HELLO_COST);
        assertThatThrownBy(
                        () ->
                                budgetService.settle(
                                        first, p, "simulated", 2, 8, pricing.calculate(2, 8)))
                .isInstanceOf(BudgetService.InvalidReservationException.class);
        budgetService.reserve(second, p, HELLO_COST);
        budgetService.settle(second, p, "simulated", 2, 8, pricing.calculate(2, 8));
        assertThat(ledgerCount(tenant.organizationId())).isEqualTo(1);
    }

    @Test
    void smallerActualChargeReleasesUnusedReservationAndCannotSettleTwice() {
        var tenant = tenant("Settlement Budget", "0.000030");
        var p = principal(tenant);
        UUID id = UUID.randomUUID();
        budgetService.reserve(id, p, new BigDecimal("0.000030"));
        budgetService.settle(id, p, "simulated", 2, 8, pricing.calculate(2, 8));
        budgetService.release(id, p);
        assertThat(state(id)).isEqualTo("SETTLED");
        var usage = billingService.getMonthlyUsage(tenant.organizationId());
        assertThat(usage.costUsd()).isEqualByComparingTo(HELLO_COST);
        assertThat(usage.reservedUsd()).isZero();
        assertThat(usage.remainingUsd()).isEqualByComparingTo("0.000012");
        assertThatThrownBy(
                        () ->
                                budgetService.settle(
                                        id, p, "simulated", 2, 8, pricing.calculate(2, 8)))
                .isInstanceOf(BudgetService.InvalidReservationException.class);
        assertThat(ledgerCount(tenant.organizationId())).isEqualTo(1);
    }

    @Test
    void actualCostAboveReservationMustNotSettle() {
        var tenant = tenant("Exceeded Reservation", "0.000100");
        var p = principal(tenant);
        UUID id = UUID.randomUUID();
        budgetService.reserve(id, p, new BigDecimal("0.000010"));
        assertThatThrownBy(
                        () ->
                                budgetService.settle(
                                        id, p, "simulated", 2, 8, pricing.calculate(2, 8)))
                .isInstanceOf(BudgetService.InvalidReservationException.class);
        assertThat(state(id)).isEqualTo("RESERVED");
        assertThat(ledgerCount(tenant.organizationId())).isZero();
        budgetService.release(id, p);
        assertThat(billingService.getMonthlyUsage(tenant.organizationId()).reservedUsd()).isZero();
    }

    @Test
    void ledgerInsertFailureMustRollbackSettlement() {
        var tenant = tenant("Rollback Budget", "0.000018");
        var p = principal(tenant);
        UUID id = UUID.randomUUID();
        budgetService.reserve(id, p, HELLO_COST);
        // Invalid provider violates V2's check constraint after the state update.
        assertThatThrownBy(() -> budgetService.settle(id, p, "", 2, 8, pricing.calculate(2, 8)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(state(id)).isEqualTo("RESERVED");
        assertThat(ledgerCount(tenant.organizationId())).isZero();
        assertThat(billingService.getMonthlyUsage(tenant.organizationId()).reservedUsd())
                .isEqualByComparingTo(HELLO_COST);
        budgetService.release(id, p);
        assertThat(billingService.getMonthlyUsage(tenant.organizationId()).remainingUsd())
                .isEqualByComparingTo(HELLO_COST);
    }

    @Test
    void legacyLedgerCostsMustReduceAvailableBudget() throws Exception {
        var tenant = tenant("Legacy Budget", "0.000030");
        jdbc.update(
                """
            INSERT INTO billing_ledger (request_id, organization_id, api_key_id, provider,
                input_tokens, output_tokens, input_price_per_million, output_price_per_million,
                cost_usd, billing_month)
            VALUES (?, ?, ?, 'simulated', 2, 8, 1, 2, 0.000018, ?)
            """,
                UUID.randomUUID(),
                tenant.organizationId(),
                tenant.apiKeyId(),
                currentMonth());
        assertThat(chat(tenant.apiKey())).isEqualTo(429);
        assertThat(ledgerCount(tenant.organizationId())).isEqualTo(1);
        assertThat(billingService.getMonthlyUsage(tenant.organizationId()).remainingUsd())
                .isEqualByComparingTo("0.000012");
    }

    @Test
    void settlementMustKeepReservationAccountingMonth() throws Exception {
        var tenant = tenant("Month Boundary", "0.000018");
        var p = principal(tenant);
        UUID id = UUID.randomUUID();
        budgetService.reserve(id, p, HELLO_COST);
        // Simulate an outstanding reservation from the previous month.
        LocalDate previous = currentMonth().minusMonths(1);
        jdbc.update(
                "UPDATE budget_reservations SET billing_month = ? WHERE request_id = ?",
                previous,
                id);
        budgetService.settle(id, p, "simulated", 2, 8, pricing.calculate(2, 8));
        LocalDate ledgerMonth =
                jdbc.queryForObject(
                        "SELECT billing_month FROM billing_ledger WHERE request_id = ?",
                        (rs, rowNum) -> rs.getObject(1, LocalDate.class),
                        id);
        assertThat(ledgerMonth).isEqualTo(previous);
        assertThat(billingService.getMonthlyUsage(tenant.organizationId()).costUsd()).isZero();
        assertThat(chat(tenant.apiKey())).isEqualTo(200);
        assertThat(ledgerCount(tenant.organizationId())).isEqualTo(2);
        assertThat(billingService.getMonthlyUsage(tenant.organizationId()).costUsd())
                .isEqualByComparingTo(HELLO_COST);
    }

    @Test
    void exhaustedTenantMustNotBlockOtherOrganization() throws Exception {
        var first = tenant("Zero Budget", "0");
        var second = tenant("Independent Budget", "0.000018");
        assertThat(chat(first.apiKey())).isEqualTo(429);
        assertThat(chat(second.apiKey())).isEqualTo(200);
        assertThat(ledgerCount(first.organizationId())).isZero();
        assertThat(ledgerCount(second.organizationId())).isEqualTo(1);
    }

    @Test
    void reservationCanOnlyBeChangedByOwningPrincipal() {
        var first = tenant("Reservation Owner", "0.000018");
        var anotherKey =
                tenantService.createKey(
                        new TenantPrincipal(first.organizationId(), first.apiKeyId()), "other-key");
        var second = tenant("Other Organization", "0.000018");
        var p = principal(first);
        UUID id = UUID.randomUUID();
        budgetService.reserve(id, p, HELLO_COST);
        budgetService.release(id, principal(anotherKey));
        budgetService.release(id, principal(second));
        assertThat(state(id)).isEqualTo("RESERVED");
        assertThatThrownBy(
                        () ->
                                budgetService.settle(
                                        id,
                                        principal(anotherKey),
                                        "simulated",
                                        2,
                                        8,
                                        pricing.calculate(2, 8)))
                .isInstanceOf(BudgetService.InvalidReservationException.class);
        assertThatThrownBy(
                        () ->
                                budgetService.settle(
                                        id,
                                        principal(second),
                                        "simulated",
                                        2,
                                        8,
                                        pricing.calculate(2, 8)))
                .isInstanceOf(BudgetService.InvalidReservationException.class);
        budgetService.settle(id, p, "simulated", 2, 8, pricing.calculate(2, 8));
        assertThat(ledgerCount(first.organizationId())).isEqualTo(1);
        assertThat(ledgerCount(second.organizationId())).isZero();
    }

    @Test
    void zeroCostReservationShouldWorkWithZeroBudget() {
        var tenant = tenant("Free Budget", "0");
        var p = principal(tenant);
        var free = new PricingEngine(BigDecimal.ZERO, BigDecimal.ZERO);
        UUID id = UUID.randomUUID();
        budgetService.reserve(id, p, BigDecimal.ZERO);
        budgetService.settle(id, p, "simulated", 2, 8, free.calculate(2, 8));
        var usage = billingService.getMonthlyUsage(tenant.organizationId());
        assertThat(usage.successfulRequests()).isEqualTo(1);
        assertThat(usage.costUsd()).isZero();
        assertThat(usage.reservedUsd()).isZero();
        assertThat(usage.remainingUsd()).isZero();
    }
}
