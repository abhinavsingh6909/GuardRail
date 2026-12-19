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
            "guardrail.resilience.enabled=true", "guardrail.provider.mode=UNAVAILABLE",
            "guardrail.provider.delay-ms=0", "guardrail.resilience.fallback-mode=SUCCESS",
            "guardrail.resilience.fallback-delay-ms=0",
                    "guardrail.resilience.attempt-timeout-ms=1000",
            "guardrail.resilience.failure-threshold=2", "guardrail.resilience.cooldown-ms=60000",
            "guardrail.resilience.workers=4", "guardrail.cache.enabled=true",
            "guardrail.ratelimit.requests-per-minute=120",
                    "guardrail.ratelimit.tokens-per-minute=120000",
            "guardrail.pricing.input-usd-per-million=1",
                    "guardrail.pricing.output-usd-per-million=2"
        })
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class ProviderFailoverIntegrationTest {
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
    void fallbackSettlesOnceAndCircuitSkipPreservesBudgetQuotaAndCacheIsolation() throws Exception {
        var denied = tenants.onboard(new OnboardRequest("Denied route", BigDecimal.ZERO));
        chat(denied.apiKey())
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("BUDGET_EXCEEDED"));

        var tenant =
                tenants.onboard(new OnboardRequest("Failover route", new BigDecimal("0.000054")));
        for (int i = 0; i < 3; i++) {
            chat(tenant.apiKey())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.provider").value("simulated-fallback"))
                    .andExpect(jsonPath("$.response").value("Simulated response for: Hello"))
                    .andExpect(jsonPath("$.providerAttempts").value(i < 2 ? 2 : 1))
                    .andExpect(
                            jsonPath("$.primaryOutcome")
                                    .value(i < 2 ? "UNAVAILABLE" : "CIRCUIT_OPEN"))
                    .andExpect(jsonPath("$.cacheStatus").value("BYPASS"))
                    .andExpect(jsonPath("$.usage.costUsd").value(0.000018));
        }
        chat(tenant.apiKey())
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("BUDGET_EXCEEDED"));
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM billing_ledger WHERE organization_id=? AND provider='simulated-fallback'",
                                Long.class,
                                tenant.organizationId()))
                .isEqualTo(3L);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM billing_ledger WHERE organization_id=?",
                                Long.class,
                                tenant.organizationId()))
                .isEqualTo(3L);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT SUM(cost_usd) FROM billing_ledger WHERE organization_id=?",
                                BigDecimal.class,
                                tenant.organizationId()))
                .isEqualByComparingTo("0.000054");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM budget_reservations WHERE organization_id=? AND status='SETTLED'",
                                Long.class,
                                tenant.organizationId()))
                .isEqualTo(3L);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM budget_reservations WHERE organization_id=? AND status='RESERVED'",
                                Long.class,
                                tenant.organizationId()))
                .isZero();
    }
}
