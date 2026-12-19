package io.github.abhinavsingh6909.guardrail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.KeyIssued;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OnboardRequest;
import io.github.abhinavsingh6909.guardrail.tenant.TenantService;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
            "guardrail.ratelimit.requests-per-minute=5",
            "guardrail.ratelimit.tokens-per-minute=50",
            "guardrail.ratelimit.auth-requests-per-minute=30",
            "guardrail.pricing.input-usd-per-million=1.000000",
            "guardrail.pricing.output-usd-per-million=2.000000",
            "guardrail.provider.mode=SUCCESS"
        })
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class RateLimitIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired TenantService tenants;
    @Autowired StringRedisTemplate redis;
    @Autowired JdbcTemplate jdbc;

    private KeyIssued tenant(String budget) {
        return tenants.onboard(new OnboardRequest("Rate limit test", new BigDecimal(budget)));
    }

    private ResultActions chat(String key, String prompt, String ip) throws Exception {
        return mvc.perform(
                post("/api/v1/chat")
                        .with(
                                request -> {
                                    request.setRemoteAddr(ip);
                                    return request;
                                })
                        .header("X-API-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prompt\":\"" + prompt + "\"}"));
    }

    private String quota(KeyIssued tenant) {
        return "guardrail:rl:chat:" + tenant.organizationId();
    }

    private long countLedger(KeyIssued tenant) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM billing_ledger WHERE organization_id = ?",
                Long.class,
                tenant.organizationId());
    }

    @Test
    void requestLimitIsSharedAcrossKeysAndIsolatedBetweenOrganizations() throws Exception {
        var a = tenant("100");
        var b = tenants.createKey(new TenantPrincipal(a.organizationId(), a.apiKeyId()), "second");
        var other = tenant("100");
        for (int i = 0; i < 5; i++) {
            chat(i % 2 == 0 ? a.apiKey() : b.apiKey(), "Hi", "192.0.2.1")
                    .andExpect(status().isOk());
        }
        chat(b.apiKey(), "Hi", "192.0.2.1")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
                .andExpect(header().exists("Retry-After"));
        assertThat(redis.opsForValue().get(quota(a))).isEqualTo("5:40");
        assertThat(countLedger(a)).isEqualTo(5L);
        chat(other.apiKey(), "Hi", "192.0.2.1").andExpect(status().isOk());
        assertThat(countLedger(other)).isEqualTo(1L);
    }

    @Test
    void tokenLimitRejectsWithoutConsumingEitherCounter() throws Exception {
        var a = tenant("100");
        chat(a.apiKey(), "a".repeat(72), "192.0.2.2").andExpect(status().isOk());
        assertThat(redis.opsForValue().get(quota(a))).isEqualTo("1:42");
        // 10 tokens would exceed the remaining 8, but a smaller request fits.
        chat(a.apiKey(), "Hello", "192.0.2.2")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        assertThat(redis.opsForValue().get(quota(a))).isEqualTo("1:42");
        chat(a.apiKey(), "Hi", "192.0.2.2").andExpect(status().isOk());
        assertThat(redis.opsForValue().get(quota(a))).isEqualTo("2:50");
        chat(a.apiKey(), "Hi", "192.0.2.2").andExpect(status().isTooManyRequests());
        assertThat(countLedger(a)).isEqualTo(2L);
    }

    @Test
    void requestTooLargeForAnEmptyWindowDoesNotConsumeQuota() throws Exception {
        var a = tenant("100");
        chat(a.apiKey(), "a".repeat(100), "192.0.2.3")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOKEN_LIMIT_EXCEEDED"))
                .andExpect(header().doesNotExist("Retry-After"));
        assertThat(redis.hasKey(quota(a))).isFalse();
        assertThat(countLedger(a)).isZero();
        chat(a.apiKey(), "Hi", "192.0.2.3").andExpect(status().isOk());
    }

    @Test
    void twentyConcurrentRequestsAcrossTwoKeysCannotExceedQuota() throws Exception {
        var a = tenant("100");
        var b =
                tenants.createKey(
                        new TenantPrincipal(a.organizationId(), a.apiKeyId()), "concurrent");
        var ready = new CountDownLatch(20);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(20);
        var futures = new ArrayList<Future<Integer>>();
        try {
            for (int i = 0; i < 20; i++) {
                String key = i % 2 == 0 ? a.apiKey() : b.apiKey();
                futures.add(
                        pool.submit(
                                () -> {
                                    ready.countDown();
                                    if (!start.await(15, TimeUnit.SECONDS))
                                        throw new IllegalStateException("Start timeout");
                                    var response =
                                            chat(key, "Hi", "192.0.2.4").andReturn().getResponse();
                                    if (response.getStatus() == 429) {
                                        assertThat(response.getContentAsString())
                                                .contains("RATE_LIMITED");
                                    }
                                    return response.getStatus();
                                }));
            }
            assertThat(ready.await(15, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            var statuses = new ArrayList<Integer>();
            for (var future : futures) statuses.add(future.get(30, TimeUnit.SECONDS));
            assertThat(statuses.stream().filter(code -> code == 200).count()).isEqualTo(5);
            assertThat(statuses.stream().filter(code -> code == 429).count()).isEqualTo(15);
        } finally {
            start.countDown();
            pool.shutdownNow();
            pool.awaitTermination(10, TimeUnit.SECONDS);
        }
        assertThat(redis.opsForValue().get(quota(a))).isEqualTo("5:40");
        assertThat(countLedger(a)).isEqualTo(5L);
    }

    @Test
    void quotaExpiresAndAcceptedRequestsDoNotExtendTheWindow() throws Exception {
        var a = tenant("100");
        chat(a.apiKey(), "Hi", "192.0.2.5").andExpect(status().isOk());
        assertThat(redis.getExpire(quota(a), TimeUnit.MILLISECONDS)).isBetween(1L, 60_000L);
        // Shorten the real Redis TTL to make expiry testing fast and deterministic.
        assertThat(redis.expire(quota(a), Duration.ofSeconds(3))).isTrue();
        chat(a.apiKey(), "Hi", "192.0.2.5").andExpect(status().isOk());
        assertThat(redis.getExpire(quota(a), TimeUnit.MILLISECONDS)).isBetween(1L, 3000L);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        while (Boolean.TRUE.equals(redis.hasKey(quota(a))) && System.nanoTime() < deadline) {
            Thread.sleep(25);
        }
        assertThat(redis.hasKey(quota(a))).isFalse();
        chat(a.apiKey(), "Hi", "192.0.2.5").andExpect(status().isOk());
        assertThat(redis.opsForValue().get(quota(a))).isEqualTo("1:8");
    }

    @Test
    void budgetRejectionsStillConsumeAdmissionQuotaButDoNotBill() throws Exception {
        var a = tenant("0");
        for (int i = 0; i < 5; i++) {
            chat(a.apiKey(), "Hi", "192.0.2.6")
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.code").value("BUDGET_EXCEEDED"));
        }
        chat(a.apiKey(), "Hi", "192.0.2.6")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        assertThat(redis.opsForValue().get(quota(a))).isEqualTo("5:40");
        assertThat(countLedger(a)).isZero();
    }

    @Test
    void authThrottleUsesSocketPeerInsteadOfForwardedHeader() throws Exception {
        var a = tenant("100");
        for (int i = 0; i < 30; i++) {
            mvc.perform(
                            get("/api/v1/organization")
                                    .with(
                                            request -> {
                                                request.setRemoteAddr("192.0.2.7");
                                                return request;
                                            })
                                    .header("X-API-Key", "invalid")
                                    .header("X-Forwarded-For", "198.51.100." + (i + 1)))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(
                        get("/api/v1/organization")
                                .with(
                                        request -> {
                                            request.setRemoteAddr("192.0.2.7");
                                            return request;
                                        })
                                .header("X-API-Key", a.apiKey())
                                .header("X-Forwarded-For", "203.0.113.10"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("AUTH_RATE_LIMITED"))
                .andExpect(header().exists("Retry-After"));
        mvc.perform(
                        get("/api/v1/organization")
                                .with(
                                        request -> {
                                            request.setRemoteAddr("192.0.2.8");
                                            return request;
                                        })
                                .header("X-API-Key", a.apiKey()))
                .andExpect(status().isOk());
    }

    @Test
    void invalidRedisChatStateFailsClosedWithoutBilling() throws Exception {
        var a = tenant("100");
        redis.opsForList().leftPush(quota(a), "wrong-type");
        try {
            chat(a.apiKey(), "Hi", "192.0.2.9")
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("RATE_LIMIT_UNAVAILABLE"));
            assertThat(countLedger(a)).isZero();
        } finally {
            redis.delete(quota(a));
        }
    }

    @Test
    void invalidRedisAuthStateFailsClosedButStatusRemainsPublic() throws Exception {
        var a = tenant("100");
        String key = "guardrail:rl:auth:192.0.2.10";
        redis.opsForList().leftPush(key, "wrong-type");
        try {
            chat(a.apiKey(), "Hi", "192.0.2.10")
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("RATE_LIMIT_UNAVAILABLE"));
            mvc.perform(
                            get("/api/v1/status")
                                    .with(
                                            request -> {
                                                request.setRemoteAddr("192.0.2.10");
                                                return request;
                                            }))
                    .andExpect(status().isOk());
            assertThat(countLedger(a)).isZero();
        } finally {
            redis.delete(key);
        }
    }
}
