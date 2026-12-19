package io.github.abhinavsingh6909.guardrail.service;

import io.github.abhinavsingh6909.guardrail.billing.BillingDtos.ChatUsage;
import io.github.abhinavsingh6909.guardrail.billing.BudgetService;
import io.github.abhinavsingh6909.guardrail.billing.PricingEngine;
import io.github.abhinavsingh6909.guardrail.billing.PricingEngine.Charge;
import io.github.abhinavsingh6909.guardrail.billing.TokenEstimator;
import io.github.abhinavsingh6909.guardrail.cache.ResponseCache;
import io.github.abhinavsingh6909.guardrail.cache.ResponseCache.Status;
import io.github.abhinavsingh6909.guardrail.dto.ChatRequest;
import io.github.abhinavsingh6909.guardrail.dto.ChatResponse;
import io.github.abhinavsingh6909.guardrail.provider.LlmProvider;
import io.github.abhinavsingh6909.guardrail.ratelimit.RateLimitService;
import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class GatewayService {
    private static final Logger logger = LoggerFactory.getLogger(GatewayService.class);
    private static final BigDecimal ZERO_COST = BigDecimal.ZERO.setScale(12);
    private final LlmProvider provider;
    private final TokenEstimator tokenEstimator;
    private final PricingEngine pricingEngine;
    private final BudgetService budgetService;
    private final RateLimitService rateLimiter;
    private final ResponseCache cache;

    public GatewayService(
            LlmProvider provider,
            TokenEstimator tokenEstimator,
            PricingEngine pricingEngine,
            BudgetService budgetService,
            RateLimitService rateLimiter,
            ResponseCache cache) {
        this.provider = provider;
        this.tokenEstimator = tokenEstimator;
        this.pricingEngine = pricingEngine;
        this.budgetService = budgetService;
        this.rateLimiter = rateLimiter;
        this.cache = cache;
    }

    // Do not annotate this orchestration method with @Transactional.
    public ChatResponse chat(TenantPrincipal principal, UUID requestId, ChatRequest request) {
        Objects.requireNonNull(principal);
        Objects.requireNonNull(requestId);

        int inputTokens = tokenEstimator.estimate(request.prompt());
        int maxOutputBytes = provider.maxOutputBytes(request.prompt());
        int maxOutputTokens = tokenEstimator.estimateBytes(maxOutputBytes);
        Charge maximum = pricingEngine.calculate(inputTokens, maxOutputTokens);

        // Cache hits consume the same conservative admission quota as misses.
        rateLimiter.checkChat(
                principal.organizationId(), Math.addExact(inputTokens, maxOutputTokens));

        Optional<String> key =
                cache.keyFor(
                        principal.organizationId(), provider.cacheNamespace(), request.prompt());
        Status cacheStatus = Status.BYPASS;
        if (key.isPresent()) {
            var lookup = cache.lookup(key.get(), maxOutputBytes);
            cacheStatus = lookup.status();
            if (cacheStatus == Status.HIT) {
                String cached = lookup.response();
                BigDecimal savings =
                        pricingEngine
                                .calculate(inputTokens, tokenEstimator.estimate(cached))
                                .costUsd();
                // No provider invocation, reservation or billing row on a cache hit.
                return new ChatResponse(
                        provider.name(),
                        cached,
                        new ChatUsage(0, 0, ZERO_COST, true),
                        Status.HIT,
                        savings,
                        0,
                        "NOT_ATTEMPTED");
            }
        }

        budgetService.reserve(requestId, principal, maximum.costUsd());
        String response;
        ChatUsage usage;
        LlmProvider.ProviderResult result;
        try {
            result = provider.generateResult(request.prompt());
            response = result.response();
            int outputBytes = response.getBytes(StandardCharsets.UTF_8).length;
            if (outputBytes > maxOutputBytes) {
                throw new BudgetService.InvalidReservationException();
            }
            int outputTokens = tokenEstimator.estimateBytes(outputBytes);
            Charge charge = pricingEngine.calculate(inputTokens, outputTokens);
            budgetService.settle(
                    requestId, principal, result.provider(), inputTokens, outputTokens, charge);
            usage = new ChatUsage(inputTokens, outputTokens, charge.costUsd(), true);
        } catch (RuntimeException failure) {
            releaseAfterFailure(requestId, principal);
            throw failure;
        }

        // Cache writes are after the financial transaction has committed.
        if (cacheStatus == Status.MISS) {
            cache.store(key.orElseThrow(), response, maxOutputBytes);
        }
        return new ChatResponse(
                result.provider(),
                response,
                usage,
                cacheStatus,
                ZERO_COST,
                result.providerAttempts(),
                result.primaryOutcome());
    }

    private void releaseAfterFailure(UUID requestId, TenantPrincipal principal) {
        boolean interrupted = Thread.interrupted();
        try {
            budgetService.release(requestId, principal);
        } catch (RuntimeException cleanupFailure) {
            logger.warn("Reservation cleanup failed: requestId={}", requestId);
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
