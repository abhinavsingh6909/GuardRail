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

@SpringBootTest(
        properties = {
            "guardrail.resilience.enabled=true", "guardrail.provider.mode=UNAVAILABLE",
            "guardrail.provider.delay-ms=0", "guardrail.resilience.fallback-mode=UNAVAILABLE",
            "guardrail.resilience.fallback-delay-ms=0",
                    "guardrail.resilience.attempt-timeout-ms=1000",
            "guardrail.resilience.failure-threshold=1", "guardrail.resilience.cooldown-ms=60000",
            "guardrail.resilience.workers=4", "guardrail.cache.enabled=false"
        })
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class ProviderTotalFailureIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired TenantService tenants;
    @Autowired JdbcTemplate jdbc;

    @Test
    void bothProvidersFailAndBothOpenCircuitsLeaveNoChargesOrPendingReservations()
            throws Exception {
        var tenant = tenants.onboard(new OnboardRequest("Both unavailable", new BigDecimal("100")));
        for (String code : new String[] {"PROVIDER_UNAVAILABLE", "PROVIDER_CIRCUIT_OPEN"}) {
            mvc.perform(
                            post("/api/v1/chat")
                                    .header("X-API-Key", tenant.apiKey())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"prompt\":\"Hello\"}"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value(code));
        }
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM billing_ledger WHERE organization_id=?",
                                Long.class,
                                tenant.organizationId()))
                .isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM budget_reservations WHERE organization_id=? AND status='RELEASED'",
                                Long.class,
                                tenant.organizationId()))
                .isEqualTo(2L);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM budget_reservations WHERE organization_id=? AND status='RESERVED'",
                                Long.class,
                                tenant.organizationId()))
                .isZero();
    }
}
