package io.github.abhinavsingh6909.guardrail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.github.abhinavsingh6909.guardrail.filter.ChatMetricsFilter;
import io.github.abhinavsingh6909.guardrail.observability.ChatMetrics;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OnboardRequest;
import io.github.abhinavsingh6909.guardrail.tenant.TenantService;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(
        properties = {
            "guardrail.admin.key=" + ObservabilityIntegrationTest.ADMIN,
            "guardrail.cache.enabled=true",
            "guardrail.resilience.enabled=false",
            "guardrail.provider.mode=SUCCESS",
            "guardrail.provider.delay-ms=0",
            "guardrail.ratelimit.requests-per-minute=3",
            "guardrail.ratelimit.tokens-per-minute=120000",
            "guardrail.ratelimit.auth-requests-per-minute=600",
            "logging.level.io.github.abhinavsingh6909.guardrail.filter.ChatMetricsFilter=DEBUG"
        })
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class ObservabilityIntegrationTest {
    static final String ADMIN = "abababababababababababababababababababababababababababababababab";
    @Autowired MockMvc mvc;
    @Autowired TenantService tenants;
    @Autowired ChatMetricsFilter metrics;

    private String tenant(String budget) {
        return tenants.onboard(
                        new OnboardRequest(
                                "Metrics test " + UUID.randomUUID(), new BigDecimal(budget)))
                .apiKey();
    }

    private ResultActions chat(String key, String body) throws Exception {
        return mvc.perform(
                post("/api/v1/chat")
                        .header("X-API-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body));
    }

    @Test
    void onlyAdministratorCanReadMetricsAndScrapesDoNotCountAsChat() throws Exception {
        var before = metrics.snapshot();
        mvc.perform(get("/api/v1/admin/metrics")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/admin/metrics").header("X-API-Key", tenant("100")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/metrics").header("X-Admin-Key", ADMIN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(before.completed()))
                .andExpect(jsonPath("$.latencyBuckets").isMap());
        assertThat(metrics.snapshot().completed()).isEqualTo(before.completed());
    }

    @Test
    void countsAuthenticationValidationCacheQuotaAndBudgetWithoutLeakingInputs(
            CapturedOutput output) throws Exception {
        var before = metrics.snapshot();
        String key = tenant("100");
        String marker = "SECRET_METRICS_" + UUID.randomUUID();
        String body = "{\"prompt\":\"" + marker + "\"}";
        String requestId =
                chat(key, body)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.cacheStatus").value("MISS"))
                        .andReturn()
                        .getResponse()
                        .getHeader("X-Request-Id");
        chat(key, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cacheStatus").value("HIT"));
        chat(key, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cacheStatus").value("HIT"));
        chat(key, body)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        chat(tenant("0"), body)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("BUDGET_EXCEEDED"));
        chat(tenant("100"), "{}").andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/chat").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());

        var after = metrics.snapshot();
        assertThat(after.completed() - before.completed()).isEqualTo(7L);
        assertThat(after.inFlight()).isZero();
        assertThat(after.successfulProviderAttempts() - before.successfulProviderAttempts())
                .isEqualTo(1L);
        assertThat(
                        after.statusCounts().get(ChatMetrics.Status.HTTP_200)
                                - before.statusCounts().get(ChatMetrics.Status.HTTP_200))
                .isEqualTo(3L);
        assertThat(
                        after.statusCounts().get(ChatMetrics.Status.HTTP_401)
                                - before.statusCounts().get(ChatMetrics.Status.HTTP_401))
                .isEqualTo(1L);
        assertThat(
                        after.successfulCacheCounts().get(ChatMetrics.Cache.HIT)
                                - before.successfulCacheCounts().get(ChatMetrics.Cache.HIT))
                .isEqualTo(2L);
        assertThat(
                        after.rejectionCounts().get(ChatMetrics.Rejection.RATE_LIMITED)
                                - before.rejectionCounts().get(ChatMetrics.Rejection.RATE_LIMITED))
                .isEqualTo(1L);
        assertThat(
                        after.rejectionCounts().get(ChatMetrics.Rejection.BUDGET_EXCEEDED)
                                - before.rejectionCounts()
                                        .get(ChatMetrics.Rejection.BUDGET_EXCEEDED))
                .isEqualTo(1L);
        var response =
                mvc.perform(get("/api/v1/admin/metrics").header("X-Admin-Key", ADMIN))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        assertThat(response).doesNotContain(marker, key, ADMIN, requestId);
        assertThat(output.getAll())
                .contains("Chat completed: requestId=" + requestId)
                .doesNotContain(marker, key, ADMIN);
    }
}
