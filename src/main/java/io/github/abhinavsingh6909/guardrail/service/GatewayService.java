package io.github.abhinavsingh6909.guardrail.service;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import io.github.abhinavsingh6909.guardrail.billing.BillingDtos.ChatUsage;
import io.github.abhinavsingh6909.guardrail.billing.BudgetService;
import io.github.abhinavsingh6909.guardrail.billing.PricingEngine;
import io.github.abhinavsingh6909.guardrail.billing.PricingEngine.Charge;
import io.github.abhinavsingh6909.guardrail.billing.TokenEstimator;
import io.github.abhinavsingh6909.guardrail.dto.ChatRequest;
import io.github.abhinavsingh6909.guardrail.dto.ChatResponse;
import io.github.abhinavsingh6909.guardrail.provider.LlmProvider;
import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;
import io.github.abhinavsingh6909.guardrail.ratelimit.RateLimitService;

@Service
public class GatewayService {
    private static final Logger logger = LoggerFactory.getLogger(GatewayService.class);
    private final LlmProvider provider;
    private final TokenEstimator tokenEstimator;
    private final PricingEngine pricingEngine;
    private final BudgetService budgetService;
    private final RateLimitService rateLimiter;

    public GatewayService(LlmProvider provider, TokenEstimator tokenEstimator,
                          PricingEngine pricingEngine, BudgetService budgetService, RateLimitService rateLimiter) {
        this.provider = provider;
        this.tokenEstimator = tokenEstimator;
        this.pricingEngine = pricingEngine;
        this.budgetService = budgetService;
        this.rateLimiter = rateLimiter;
    }

    // Do not annotate this orchestration method with @Transactional.
    public ChatResponse chat(TenantPrincipal principal, UUID requestId, ChatRequest request) {
        Objects.requireNonNull(principal);
        Objects.requireNonNull(requestId);

        int inputTokens = tokenEstimator.estimate(request.prompt());
        int maxOutputBytes = provider.maxOutputBytes(request.prompt());
        int maxOutputTokens = tokenEstimator.estimateBytes(maxOutputBytes);
        Charge maximum = pricingEngine.calculate(inputTokens, maxOutputTokens);

        rateLimiter.checkChat(principal.organizationId(), Math.addExact(inputTokens, maxOutputTokens));
        budgetService.reserve(requestId, principal, maximum.costUsd());

        try {
            String response = provider.generate(request.prompt());
            int outputBytes = response.getBytes(StandardCharsets.UTF_8).length;
            if (outputBytes > maxOutputBytes) {
                throw new BudgetService.InvalidReservationException();
            }
            int outputTokens = tokenEstimator.estimateBytes(outputBytes);
            Charge charge = pricingEngine.calculate(inputTokens, outputTokens);
            String providerName = provider.name();

            budgetService.settle(requestId, principal, providerName,
                inputTokens, outputTokens, charge);

            return new ChatResponse(providerName, response,
                new ChatUsage(inputTokens, outputTokens, charge.costUsd(), true));
        } catch (RuntimeException failure) {
            releaseAfterFailure(requestId, principal);
            throw failure;
        }
    }

    private void releaseAfterFailure(UUID requestId, TenantPrincipal principal) {
        // Permit cleanup of an interrupted simulated request, then restore the flag.
        boolean interrupted = Thread.interrupted();
        try {
            budgetService.release(requestId, principal);
        } catch (RuntimeException cleanupFailure) {
            // Fail closed: an unresolved reservation continues consuming budget.
            logger.warn("Reservation cleanup failed: requestId={}", requestId);
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
