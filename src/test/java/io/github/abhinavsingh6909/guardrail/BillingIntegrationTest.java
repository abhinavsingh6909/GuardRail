
package io.github.abhinavsingh6909.guardrail;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import io.github.abhinavsingh6909.guardrail.billing.BillingService;
import io.github.abhinavsingh6909.guardrail.billing.PricingEngine;
import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;
import io.github.abhinavsingh6909.guardrail.tenant.TenantService;

import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.KeyIssued;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OnboardRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "guardrail.pricing.input-usd-per-million=1.000000",
    "guardrail.pricing.output-usd-per-million=2.000000"
})
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class BillingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private BillingService billingService;

    @Autowired
    private PricingEngine pricingEngine;

    @Autowired
    private JdbcTemplate jdbc;

    private KeyIssued createTenant(String name) {

        return tenantService.onboard(
            new OnboardRequest(
                name,
                new BigDecimal("100.000000")
            )
        );
    }

    private MvcResult chat(
            String apiKey,
            String prompt) throws Exception {

        return mockMvc.perform(
                post("/api/v1/chat")
                    .header("X-API-Key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"prompt\":\"" + prompt + "\"}"
                    ))
            .andExpect(status().isOk())
            .andReturn();
    }

    private UUID requestId(MvcResult result) {

        return UUID.fromString(
            result.getResponse()
                .getHeader("X-Request-Id")
        );
    }

    private long countRows(UUID organizationId) {

        return jdbc.queryForObject("""
            SELECT COUNT(*)
            FROM billing_ledger
            WHERE organization_id = ?
            """,
            Long.class,
            organizationId
        );
    }

    @Test
    void successfulChatShouldPersistExactBilling()
            throws Exception {

        KeyIssued tenant =
            createTenant("Billing Test");

        MvcResult result = chat(
            tenant.apiKey(),
            "Hello"
        );

        jsonPath("$.usage.inputTokens")
            .value(2)
            .match(result);

        jsonPath("$.usage.outputTokens")
            .value(8)
            .match(result);

        jsonPath("$.usage.costUsd")
            .value(0.000018)
            .match(result);

        jsonPath("$.usage.estimated")
            .value(true)
            .match(result);

        Map<String, Object> row =
            jdbc.queryForMap("""
                SELECT *
                FROM billing_ledger
                WHERE request_id = ?
                """,
                requestId(result)
            );

        assertThat(row.get("organization_id"))
            .isEqualTo(tenant.organizationId());

        assertThat(row.get("api_key_id"))
            .isEqualTo(tenant.apiKeyId());

        assertThat(row.get("provider"))
            .isEqualTo("simulated");

        assertThat(row.get("input_tokens"))
            .isEqualTo(2);

        assertThat(row.get("output_tokens"))
            .isEqualTo(8);

        assertThat(
            (BigDecimal) row.get("input_price_per_million")
        ).isEqualByComparingTo("1.000000");

        assertThat(
            (BigDecimal) row.get("output_price_per_million")
        ).isEqualByComparingTo("2.000000");

        assertThat(
            (BigDecimal) row.get("cost_usd")
        ).isEqualByComparingTo(
            "0.000018000000"
        );

        assertThat(countRows(tenant.organizationId()))
            .isEqualTo(1L);
    }

    @Test
    void multipleKeysShouldShareOrganizationUsage()
            throws Exception {

        KeyIssued first =
            createTenant("Shared Usage");

        KeyIssued second =
            tenantService.createKey(
                first.organizationId(),
                "second-key"
            );

        chat(first.apiKey(), "Hello");

        chat(second.apiKey(), "Hi");

        mockMvc.perform(
                get("/api/v1/usage")
                    .header(
                        "X-API-Key",
                        second.apiKey()
                    ))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.successfulRequests")
                .value(2))
            .andExpect(jsonPath("$.inputTokens")
                .value(3))
            .andExpect(jsonPath("$.outputTokens")
                .value(15))
            .andExpect(jsonPath("$.costUsd")
                .value(0.000033))
            .andExpect(jsonPath("$.timezone")
                .value("UTC"))
            .andExpect(jsonPath("$.estimated")
                .value(true));

        var usage = billingService.getMonthlyUsage(
            first.organizationId()
        );

        assertThat(usage.costUsd())
            .isEqualByComparingTo(
                "0.000033000000"
            );
    }

    @Test
    void tenantIdentityMustNotBeOverridden()
            throws Exception {

        KeyIssued first =
            createTenant("Billing Tenant A");

        KeyIssued second =
            createTenant("Billing Tenant B");

        mockMvc.perform(
                post("/api/v1/chat")
                    .header("X-API-Key", first.apiKey())
                    .header(
                        "X-Organization-Id",
                        second.organizationId().toString()
                    )
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"prompt":"Hello"}
                        """))
            .andExpect(status().isOk());

        assertThat(countRows(first.organizationId()))
            .isEqualTo(1L);

        assertThat(countRows(second.organizationId()))
            .isZero();

        mockMvc.perform(
                get("/api/v1/usage")
                    .header("X-API-Key", second.apiKey())
                    .header(
                        "X-Organization-Id",
                        first.organizationId().toString()
                    ))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.successfulRequests")
                .value(0))
            .andExpect(jsonPath("$.costUsd")
                .value(0.0));
    }

    @Test
    void rejectedRequestsShouldNotCreateCharges()
            throws Exception {

        KeyIssued tenant =
            createTenant("Rejected Requests");

        Long before = jdbc.queryForObject(
            "SELECT COUNT(*) FROM billing_ledger",
            Long.class
        );

        mockMvc.perform(
                post("/api/v1/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"prompt":"Hello"}
                        """))
            .andExpect(status().isUnauthorized());

        mockMvc.perform(
                post("/api/v1/chat")
                    .header("X-API-Key", tenant.apiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"prompt":""}
                        """))
            .andExpect(status().isBadRequest());

        Long after = jdbc.queryForObject(
            "SELECT COUNT(*) FROM billing_ledger",
            Long.class
        );

        assertThat(after).isEqualTo(before);

        assertThat(countRows(tenant.organizationId()))
            .isZero();
    }

    @Test
    void usageShouldRequireAuthentication()
            throws Exception {

        mockMvc.perform(
                get("/api/v1/usage"))
            .andExpect(status().isUnauthorized());

        KeyIssued tenant =
            createTenant("Empty Usage");

        mockMvc.perform(
                get("/api/v1/usage")
                    .header("X-API-Key", tenant.apiKey()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.successfulRequests")
                .value(0))
            .andExpect(jsonPath("$.inputTokens")
                .value(0))
            .andExpect(jsonPath("$.outputTokens")
                .value(0))
            .andExpect(jsonPath("$.costUsd")
                .value(0.0));
    }

    @Test
    void previousMonthUsageShouldBeExcluded()
            throws Exception {

        KeyIssued tenant =
            createTenant("Monthly Usage");

        MvcResult oldRequest =
            chat(tenant.apiKey(), "Hello");

        var previousMonth = YearMonth.now(
            ZoneOffset.UTC
        ).minusMonths(1)
            .atDay(15)
            .atStartOfDay()
            .atOffset(ZoneOffset.UTC);

        jdbc.update("""
            UPDATE billing_ledger
            SET created_at = ?
            WHERE request_id = ?
            """,
            previousMonth,
            requestId(oldRequest)
        );

        chat(tenant.apiKey(), "Hi");

        var usage = billingService.getMonthlyUsage(
            tenant.organizationId()
        );

        assertThat(usage.successfulRequests())
            .isEqualTo(1L);

        assertThat(usage.costUsd())
            .isEqualByComparingTo(
                "0.000015000000"
            );

        assertThat(countRows(tenant.organizationId()))
            .isEqualTo(2L);
    }

    @Test
    void databaseShouldRejectMismatchedKeyOwner() {

        KeyIssued first =
            createTenant("Ledger Owner A");

        KeyIssued second =
            createTenant("Ledger Owner B");

        TenantPrincipal invalidPrincipal =
            new TenantPrincipal(
                first.organizationId(),
                second.apiKeyId()
            );

        assertThatThrownBy(() ->
            billingService.recordUsage(
                UUID.randomUUID(),
                invalidPrincipal,
                "simulated",
                2,
                8,
                pricingEngine.calculate(2, 8)
            )
        ).isInstanceOf(
            DataIntegrityViolationException.class
        );

        assertThat(countRows(first.organizationId()))
            .isZero();

        assertThat(countRows(second.organizationId()))
            .isZero();
    }

    @Test
    void duplicateRequestIdShouldBeRejected() {

        KeyIssued tenant =
            createTenant("Duplicate Request Test");

        TenantPrincipal principal =
            new TenantPrincipal(
                tenant.organizationId(),
                tenant.apiKeyId()
            );

        UUID requestId = UUID.randomUUID();

        var charge = pricingEngine.calculate(2, 8);

        billingService.recordUsage(
            requestId,
            principal,
            "simulated",
            2,
            8,
            charge
        );

        assertThatThrownBy(() ->
            billingService.recordUsage(
                requestId,
                principal,
                "simulated",
                2,
                8,
                charge
            )
        ).isInstanceOf(
            DataIntegrityViolationException.class
        );

        assertThat(countRows(tenant.organizationId()))
            .isEqualTo(1L);
    }

    @Test
    void databaseShouldRejectIncorrectCost()
            throws Exception {

        KeyIssued tenant =
            createTenant("Financial Constraint Test");

        MvcResult result =
            chat(tenant.apiKey(), "Hello");

        assertThatThrownBy(() ->
            jdbc.update("""
                UPDATE billing_ledger
                SET cost_usd = cost_usd + 1
                WHERE request_id = ?
                """,
                requestId(result)
            )
        ).isInstanceOf(
            DataIntegrityViolationException.class
        );

        var usage = billingService.getMonthlyUsage(
            tenant.organizationId()
        );

        assertThat(usage.costUsd())
            .isEqualByComparingTo(
                "0.000018000000"
            );
    }
}
