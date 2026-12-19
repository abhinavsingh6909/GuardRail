package io.github.abhinavsingh6909.guardrail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.github.abhinavsingh6909.guardrail.cache.ResponseCache;
import io.github.abhinavsingh6909.guardrail.provider.LlmProvider;
import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.KeyIssued;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OnboardRequest;
import io.github.abhinavsingh6909.guardrail.tenant.TenantService;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(
        properties = {
            "guardrail.cache.enabled=true",
            "guardrail.cache.ttl-seconds=300",
            "guardrail.provider.mode=SUCCESS",
            "guardrail.provider.delay-ms=0",
            "guardrail.ratelimit.requests-per-minute=5",
            "guardrail.ratelimit.tokens-per-minute=50",
            "guardrail.ratelimit.auth-requests-per-minute=600",
            "guardrail.pricing.input-usd-per-million=1.000000",
            "guardrail.pricing.output-usd-per-million=2.000000"
        })
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class CacheIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired TenantService tenants;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired ResponseCache cache;
    @Autowired LlmProvider provider;

    private KeyIssued tenant(String budget) {
        return tenants.onboard(new OnboardRequest("Cache test", new BigDecimal(budget)));
    }

    private ResultActions chat(String key, String prompt) throws Exception {
        return mvc.perform(
                post("/api/v1/chat")
                        .header("X-API-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"" + prompt + "\"}"));
    }

    private String cacheKey(KeyIssued tenant, String prompt) {
        return cache.keyFor(tenant.organizationId(), provider.cacheNamespace(), prompt)
                .orElseThrow();
    }

    private long countLedger(KeyIssued tenant) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM billing_ledger WHERE organization_id = ?",
                Long.class,
                tenant.organizationId());
    }

    private long countReservations(KeyIssued tenant) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM budget_reservations WHERE organization_id = ?",
                Long.class,
                tenant.organizationId());
    }

    @Test
    void repeatedPromptAcrossKeysShouldChargeOnlyOnce() throws Exception {
        var first = tenant("100");
        var second =
                tenants.createKey(
                        new TenantPrincipal(first.organizationId(), first.apiKeyId()), "secondary");
        String firstId =
                chat(first.apiKey(), "Hello")
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.cacheStatus").value("MISS"))
                        .andExpect(jsonPath("$.usage.costUsd").value(0.000018))
                        .andExpect(jsonPath("$.estimatedSavingsUsd").value(0.0))
                        .andReturn()
                        .getResponse()
                        .getHeader("X-Request-Id");
        String hitId =
                chat(second.apiKey(), "Hello")
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.cacheStatus").value("HIT"))
                        .andExpect(jsonPath("$.response").value("Simulated response for: Hello"))
                        .andExpect(jsonPath("$.usage.costUsd").value(0.0))
                        .andExpect(jsonPath("$.usage.inputTokens").value(0))
                        .andExpect(jsonPath("$.usage.outputTokens").value(0))
                        .andExpect(jsonPath("$.estimatedSavingsUsd").value(0.000018))
                        .andReturn()
                        .getResponse()
                        .getHeader("X-Request-Id");
        assertThat(hitId).isNotEqualTo(firstId);
        assertThat(countLedger(first)).isEqualTo(1L);
        assertThat(countReservations(first)).isEqualTo(1L);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM billing_ledger WHERE request_id = ?",
                                Long.class,
                                UUID.fromString(hitId)))
                .isZero();
        assertThat(redis.opsForValue().get("guardrail:rl:chat:" + first.organizationId()))
                .isEqualTo("2:20");
        mvc.perform(get("/api/v1/usage").header("X-API-Key", second.apiKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.successfulRequests").value(1))
                .andExpect(jsonPath("$.costUsd").value(0.000018));
    }

    @Test
    void cacheShouldBeIsolatedBetweenOrganizationsAndExactPrompts() throws Exception {
        var first = tenant("100");
        var other = tenant("100");
        chat(first.apiKey(), "Hello").andExpect(jsonPath("$.cacheStatus").value("MISS"));
        mvc.perform(
                        post("/api/v1/chat")
                                .header("X-API-Key", other.apiKey())
                                .header("X-Organization-Id", first.organizationId().toString())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"prompt\":\"Hello\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cacheStatus").value("MISS"));
        chat(first.apiKey(), "hello").andExpect(jsonPath("$.cacheStatus").value("MISS"));
        chat(first.apiKey(), "Hello ").andExpect(jsonPath("$.cacheStatus").value("MISS"));
        assertThat(countLedger(first)).isEqualTo(3L);
        assertThat(countLedger(other)).isEqualTo(1L);
        assertThat(cacheKey(first, "Hello")).isNotEqualTo(cacheKey(other, "Hello"));
    }

    @Test
    void freeCacheHitCanSucceedAfterBudgetIsExhaustedButMissCannot() throws Exception {
        var tenant = tenant("0.000018");
        chat(tenant.apiKey(), "Hello")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cacheStatus").value("MISS"));
        chat(tenant.apiKey(), "Hello")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cacheStatus").value("HIT"));
        chat(tenant.apiKey(), "Other")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("BUDGET_EXCEEDED"));
        assertThat(countLedger(tenant)).isEqualTo(1L);
        assertThat(redis.hasKey(cacheKey(tenant, "Other"))).isFalse();
    }

    @Test
    void cacheHitsMustStillConsumeOrganizationQuota() throws Exception {
        var tenant = tenant("100");
        for (int i = 0; i < 5; i++) {
            chat(tenant.apiKey(), "Hello")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.cacheStatus").value(i == 0 ? "MISS" : "HIT"));
        }
        chat(tenant.apiKey(), "Hello")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        assertThat(redis.opsForValue().get("guardrail:rl:chat:" + tenant.organizationId()))
                .isEqualTo("5:50");
        assertThat(countLedger(tenant)).isEqualTo(1L);
    }

    @Test
    void revokedCredentialCannotAccessWarmedCache() throws Exception {
        var first = tenant("100");
        var second =
                tenants.createKey(
                        new TenantPrincipal(first.organizationId(), first.apiKeyId()), "secondary");
        chat(first.apiKey(), "Hello").andExpect(status().isOk());
        mvc.perform(delete("/api/v1/keys/" + second.apiKeyId()).header("X-API-Key", first.apiKey()))
                .andExpect(status().isNoContent());
        chat(second.apiKey(), "Hello").andExpect(status().isUnauthorized());
        assertThat(countLedger(first)).isEqualTo(1L);
    }

    @Test
    void expiredEntryMustBecomeMissAgain() throws Exception {
        var tenant = tenant("100");
        chat(tenant.apiKey(), "Hello").andExpect(jsonPath("$.cacheStatus").value("MISS"));
        String key = cacheKey(tenant, "Hello");
        assertThat(redis.getExpire(key)).isBetween(1L, 300L);
        // Shorten this test entry's TTL to avoid waiting five minutes.
        assertThat(redis.expire(key, Duration.ofMillis(150))).isTrue();
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (Boolean.TRUE.equals(redis.hasKey(key)) && System.nanoTime() < deadline) {
            Thread.sleep(25);
        }
        assertThat(redis.hasKey(key)).isFalse();
        chat(tenant.apiKey(), "Hello")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cacheStatus").value("MISS"));
        assertThat(countLedger(tenant)).isEqualTo(2L);
    }

    @Test
    void cacheReadFailureShouldBypassWithoutBypassingBudgetOrQuota() throws Exception {
        var tenant = tenant("100");
        String key = cacheKey(tenant, "Hello");
        redis.opsForList().leftPush(key, "wrong-type");
        try {
            chat(tenant.apiKey(), "Hello")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.cacheStatus").value("BYPASS"))
                    .andExpect(jsonPath("$.usage.costUsd").value(0.000018));
            assertThat(countLedger(tenant)).isEqualTo(1L);
            assertThat(countReservations(tenant)).isEqualTo(1L);
            assertThat(redis.opsForValue().get("guardrail:rl:chat:" + tenant.organizationId()))
                    .isEqualTo("1:10");
        } finally {
            redis.delete(key);
        }
    }

    @Test
    void oversizedCacheValueMustNotBeServed() throws Exception {
        var tenant = tenant("100");
        String key = cacheKey(tenant, "Hello");
        redis.opsForValue().set(key, "x".repeat(100), Duration.ofSeconds(300));
        chat(tenant.apiKey(), "Hello")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cacheStatus").value("MISS"))
                .andExpect(jsonPath("$.response").value("Simulated response for: Hello"));
        assertThat(countLedger(tenant)).isEqualTo(1L);
        assertThat(redis.opsForValue().get(key)).isEqualTo("Simulated response for: Hello");
    }
}
