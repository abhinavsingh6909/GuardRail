package io.github.abhinavsingh6909.guardrail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.github.abhinavsingh6909.guardrail.billing.BillingService;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OnboardRequest;
import io.github.abhinavsingh6909.guardrail.tenant.TenantService;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "guardrail.provider.mode=UNAVAILABLE")
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class BillingProviderFailureIntegrationTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private TenantService tenantService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private BillingService billingService;

    @Test
    void failedProviderShouldNotCreateBillingRecord() throws Exception {
        var tenant =
                tenantService.onboard(
                        new OnboardRequest(
                                "Provider Failure Billing", new BigDecimal("100.000000")));
        mockMvc.perform(
                        post("/api/v1/chat")
                                .header("X-API-Key", tenant.apiKey())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"prompt\":\"Hello\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("PROVIDER_UNAVAILABLE"));
        Long count =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM billing_ledger WHERE organization_id = ?",
                        Long.class,
                        tenant.organizationId());
        assertThat(count).isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status FROM budget_reservations WHERE organization_id = ?",
                                String.class,
                                tenant.organizationId()))
                .isEqualTo("RELEASED");
        var usage = billingService.getMonthlyUsage(tenant.organizationId());
        assertThat(usage.reservedUsd()).isZero();
        assertThat(usage.remainingUsd()).isEqualByComparingTo("100.000000000000");
    }
}
