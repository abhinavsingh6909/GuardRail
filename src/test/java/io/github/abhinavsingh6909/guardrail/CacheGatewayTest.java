package io.github.abhinavsingh6909.guardrail;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.abhinavsingh6909.guardrail.billing.BudgetService;
import io.github.abhinavsingh6909.guardrail.billing.PricingEngine;
import io.github.abhinavsingh6909.guardrail.billing.TokenEstimator;
import io.github.abhinavsingh6909.guardrail.cache.ResponseCache;
import io.github.abhinavsingh6909.guardrail.cache.ResponseCache.Status;
import io.github.abhinavsingh6909.guardrail.dto.ChatRequest;
import io.github.abhinavsingh6909.guardrail.exception.ProviderException;
import io.github.abhinavsingh6909.guardrail.provider.LlmProvider;
import io.github.abhinavsingh6909.guardrail.provider.SimulatedLlmProvider;
import io.github.abhinavsingh6909.guardrail.provider.SimulationMode;
import io.github.abhinavsingh6909.guardrail.ratelimit.RateLimitService;
import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;
import io.github.abhinavsingh6909.guardrail.service.GatewayService;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class CacheGatewayTest {
    private final TenantPrincipal principal =
            new TenantPrincipal(UUID.randomUUID(), UUID.randomUUID());
    private final UUID requestId = UUID.randomUUID();
    private final ChatRequest request = new ChatRequest("Hello");
    private final LlmProvider provider = spy(new SimulatedLlmProvider(SimulationMode.SUCCESS, 0));
    private final BudgetService budget = mock(BudgetService.class);
    private final RateLimitService limiter = mock(RateLimitService.class);
    private final ResponseCache cache = mock(ResponseCache.class);
    private final PricingEngine pricing = new PricingEngine(BigDecimal.ONE, new BigDecimal("2"));

    private GatewayService gateway(ResponseCache chosenCache) {
        return new GatewayService(
                provider, new TokenEstimator(), pricing, budget, limiter, chosenCache);
    }

    private void arrangeLookup(Status status, String value) {
        when(cache.keyFor(principal.organizationId(), provider.cacheNamespace(), "Hello"))
                .thenReturn(Optional.of("test-key"));
        when(cache.lookup("test-key", 29)).thenReturn(new ResponseCache.Lookup(status, value));
    }

    @Test
    void rateLimitRejectionMustNotConsultCache() {
        doThrow(new RateLimitService.ExceededException(10, false))
                .when(limiter)
                .checkChat(principal.organizationId(), 10);
        assertThatThrownBy(() -> gateway(cache).chat(principal, requestId, request))
                .isInstanceOf(RateLimitService.ExceededException.class);
        verifyNoInteractions(cache, budget);
        verify(provider, never()).generate(anyString());
    }

    @Test
    void hitMustNotCallProviderOrMutateBudget() {
        arrangeLookup(Status.HIT, "Simulated response for: Hello");
        var response = gateway(cache).chat(principal, requestId, request);
        assertThat(response.cacheStatus()).isEqualTo(Status.HIT);
        assertThat(response.usage().costUsd()).isZero();
        assertThat(response.estimatedSavingsUsd()).isEqualByComparingTo("0.000018");
        verify(limiter).checkChat(principal.organizationId(), 10);
        verifyNoInteractions(budget);
        verify(provider, never()).generate(anyString());
        verify(cache, never()).store(anyString(), anyString(), anyInt());
    }

    @Test
    void settlementFailureMustNeverPopulateCache() {
        arrangeLookup(Status.MISS, null);
        doThrow(new DataIntegrityViolationException("test failure"))
                .when(budget)
                .settle(any(), any(), anyString(), anyInt(), anyInt(), any());
        assertThatThrownBy(() -> gateway(cache).chat(principal, requestId, request))
                .isInstanceOf(DataIntegrityViolationException.class);
        verify(cache, never()).store(anyString(), anyString(), anyInt());
        verify(budget).release(requestId, principal);
    }

    @Test
    void providerFailureMustNeverPopulateCache() {
        arrangeLookup(Status.MISS, null);
        doThrow(new ProviderException(ProviderException.Reason.UNAVAILABLE))
                .when(provider)
                .generate("Hello");
        assertThatThrownBy(() -> gateway(cache).chat(principal, requestId, request))
                .isInstanceOf(ProviderException.class);
        verify(cache, never()).store(anyString(), anyString(), anyInt());
        verify(budget).release(requestId, principal);
    }

    @Test
    @SuppressWarnings("unchecked")
    void cacheWriteFailureMustNotUndoSettledChargeOrFailResponse() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        var realCache = new ResponseCache(redis, true, 300);
        String key =
                realCache
                        .keyFor(principal.organizationId(), provider.cacheNamespace(), "Hello")
                        .orElseThrow();
        doThrow(new DataAccessResourceFailureException("test offline"))
                .when(values)
                .set(key, "Simulated response for: Hello", Duration.ofSeconds(300));
        var response = gateway(realCache).chat(principal, requestId, request);
        assertThat(response.cacheStatus()).isEqualTo(Status.MISS);
        assertThat(response.usage().costUsd()).isEqualByComparingTo("0.000018");
        verify(budget).settle(eq(requestId), eq(principal), eq("simulated"), eq(2), eq(8), any());
        verify(budget, never()).release(any(), any());
        verify(values).set(key, "Simulated response for: Hello", Duration.ofSeconds(300));
    }
}
