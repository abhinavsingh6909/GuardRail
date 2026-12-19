package io.github.abhinavsingh6909.guardrail;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import io.github.abhinavsingh6909.guardrail.billing.BudgetService;
import io.github.abhinavsingh6909.guardrail.billing.PricingEngine;
import io.github.abhinavsingh6909.guardrail.billing.TokenEstimator;
import io.github.abhinavsingh6909.guardrail.cache.ResponseCache;
import io.github.abhinavsingh6909.guardrail.dto.ChatRequest;
import io.github.abhinavsingh6909.guardrail.provider.LlmProvider;
import io.github.abhinavsingh6909.guardrail.ratelimit.RateLimitService;
import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;
import io.github.abhinavsingh6909.guardrail.service.GatewayService;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RateLimitGatewayTest {
    private final LlmProvider provider = mock(LlmProvider.class);
    private final BudgetService budget = mock(BudgetService.class);
    private final RateLimitService limiter = mock(RateLimitService.class);
    private final TenantPrincipal principal =
            new TenantPrincipal(UUID.randomUUID(), UUID.randomUUID());
    private final GatewayService gateway =
            new GatewayService(
                    provider,
                    new TokenEstimator(),
                    new PricingEngine(BigDecimal.ONE, new BigDecimal("2")),
                    budget,
                    limiter,
                    mock(ResponseCache.class));

    @Test
    void deniedRateLimitMustNotReserveOrCallProvider() {
        when(provider.maxOutputBytes("Hello")).thenReturn(29);
        doThrow(new RateLimitService.ExceededException(12, false))
                .when(limiter)
                .checkChat(principal.organizationId(), 10);
        assertThatThrownBy(
                        () -> gateway.chat(principal, UUID.randomUUID(), new ChatRequest("Hello")))
                .isInstanceOf(RateLimitService.ExceededException.class);
        verifyNoInteractions(budget);
        verify(provider, never()).generate(anyString());
    }

    @Test
    void unavailableRateLimitMustNotReserveOrCallProvider() {
        when(provider.maxOutputBytes("Hello")).thenReturn(29);
        doThrow(new RateLimitService.UnavailableException())
                .when(limiter)
                .checkChat(principal.organizationId(), 10);
        assertThatThrownBy(
                        () -> gateway.chat(principal, UUID.randomUUID(), new ChatRequest("Hello")))
                .isInstanceOf(RateLimitService.UnavailableException.class);
        verifyNoInteractions(budget);
        verify(provider, never()).generate(anyString());
    }
}
