package io.github.abhinavsingh6909.guardrail;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import io.github.abhinavsingh6909.guardrail.billing.BudgetService;
import io.github.abhinavsingh6909.guardrail.billing.PricingEngine;
import io.github.abhinavsingh6909.guardrail.billing.TokenEstimator;
import io.github.abhinavsingh6909.guardrail.cache.ResponseCache;
import io.github.abhinavsingh6909.guardrail.dto.ChatRequest;
import io.github.abhinavsingh6909.guardrail.exception.ProviderException;
import io.github.abhinavsingh6909.guardrail.provider.LlmProvider;
import io.github.abhinavsingh6909.guardrail.ratelimit.RateLimitService;
import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;
import io.github.abhinavsingh6909.guardrail.service.GatewayService;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

class BudgetGatewayTest {
    private final LlmProvider provider = mock(LlmProvider.class, CALLS_REAL_METHODS);
    private final BudgetService budget = mock(BudgetService.class);
    private final TenantPrincipal principal =
            new TenantPrincipal(UUID.randomUUID(), UUID.randomUUID());
    private final UUID requestId = UUID.randomUUID();

    private GatewayService gateway(PricingEngine pricing) {
        return new GatewayService(
                provider,
                new TokenEstimator(),
                pricing,
                budget,
                mock(RateLimitService.class),
                mock(ResponseCache.class));
    }

    @Test
    void rejectedBudgetMustNotCallProvider() {
        when(provider.maxOutputBytes("Hello")).thenReturn(29);
        doThrow(new BudgetService.BudgetExceededException())
                .when(budget)
                .reserve(any(), any(), any());
        var gateway = gateway(new PricingEngine(BigDecimal.ONE, new BigDecimal("2")));
        assertThatThrownBy(() -> gateway.chat(principal, requestId, new ChatRequest("Hello")))
                .isInstanceOf(BudgetService.BudgetExceededException.class);
        verify(provider, never()).generate(anyString());
        verify(budget, never()).settle(any(), any(), anyString(), anyInt(), anyInt(), any());
        verify(budget, never()).release(any(), any());
    }

    @Test
    void outputBoundViolationMustNotSettleEvenAtZeroPrice() {
        when(provider.maxOutputBytes("Hello")).thenReturn(4);
        when(provider.generate("Hello")).thenReturn("12345");
        when(provider.name()).thenReturn("simulated");
        var gateway = gateway(new PricingEngine(BigDecimal.ZERO, BigDecimal.ZERO));
        assertThatThrownBy(() -> gateway.chat(principal, requestId, new ChatRequest("Hello")))
                .isInstanceOf(BudgetService.InvalidReservationException.class);
        verify(budget).release(requestId, principal);
        verify(budget, never()).settle(any(), any(), anyString(), anyInt(), anyInt(), any());
    }

    @Test
    void cleanupFailureMustNotReplaceOriginalProviderFailure() {
        when(provider.maxOutputBytes("Hello")).thenReturn(29);
        var failure = new ProviderException(ProviderException.Reason.UNAVAILABLE);
        when(provider.generate("Hello")).thenThrow(failure);
        doThrow(new DataAccessResourceFailureException("Offline"))
                .when(budget)
                .release(requestId, principal);
        var gateway = gateway(new PricingEngine(BigDecimal.ONE, new BigDecimal("2")));
        assertThatThrownBy(() -> gateway.chat(principal, requestId, new ChatRequest("Hello")))
                .isSameAs(failure);
        verify(budget).release(requestId, principal);
        verify(budget, never()).settle(any(), any(), anyString(), anyInt(), anyInt(), any());
    }

    @Test
    void interruptedProviderMustAllowCleanupAndRestoreInterruptFlag() {
        when(provider.maxOutputBytes("Hello")).thenReturn(29);
        when(provider.generate("Hello"))
                .thenAnswer(
                        invocation -> {
                            Thread.currentThread().interrupt();
                            throw new ProviderException(ProviderException.Reason.INTERRUPTED);
                        });
        doAnswer(
                        invocation -> {
                            assertThat(Thread.currentThread().isInterrupted()).isFalse();
                            return null;
                        })
                .when(budget)
                .release(requestId, principal);
        var gateway = gateway(new PricingEngine(BigDecimal.ONE, new BigDecimal("2")));
        try {
            assertThatThrownBy(() -> gateway.chat(principal, requestId, new ChatRequest("Hello")))
                    .isInstanceOf(ProviderException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            verify(budget).release(requestId, principal);
        } finally {
            Thread.interrupted();
        }
    }
}
