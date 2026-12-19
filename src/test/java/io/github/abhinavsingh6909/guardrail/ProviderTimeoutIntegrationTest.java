package io.github.abhinavsingh6909.guardrail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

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
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(
        properties = {
            "guardrail.resilience.enabled=true", "guardrail.provider.mode=SUCCESS",
            "guardrail.provider.delay-ms=3000", "guardrail.resilience.fallback-mode=SUCCESS",
            "guardrail.resilience.fallback-delay-ms=0",
                    "guardrail.resilience.attempt-timeout-ms=250",
            "guardrail.resilience.failure-threshold=1", "guardrail.resilience.cooldown-ms=60000",
            "guardrail.resilience.workers=4", "guardrail.cache.enabled=false"
        })
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class ProviderTimeoutIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired TenantService tenants;
    @Autowired JdbcTemplate jdbc;

    private ResultActions chat(String key) throws Exception {
        return mvc.perform(
                post("/api/v1/chat")
                        .header("X-API-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"Hello\"}"));
    }

    @Test
    void timeoutIsNotRetriedButLaterRequestCanUseFallback() throws Exception {
        var tenant = tenants.onboard(new OnboardRequest("Timeout route", new BigDecimal("100")));
        chat(tenant.apiKey())
                .andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.code").value("PROVIDER_TIMEOUT"));
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM billing_ledger WHERE organization_id=?",
                                Long.class,
                                tenant.organizationId()))
                .isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status FROM budget_reservations WHERE organization_id=?",
                                String.class,
                                tenant.organizationId()))
                .isEqualTo("RELEASED");
        chat(tenant.apiKey())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("simulated-fallback"))
                .andExpect(jsonPath("$.primaryOutcome").value("CIRCUIT_OPEN"))
                .andExpect(jsonPath("$.providerAttempts").value(1));
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM billing_ledger WHERE organization_id=? AND provider='simulated-fallback'",
                                Long.class,
                                tenant.organizationId()))
                .isEqualTo(1L);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM budget_reservations WHERE organization_id=? AND status='RESERVED'",
                                Long.class,
                                tenant.organizationId()))
                .isZero();
    }
}
