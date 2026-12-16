
package io.github.abhinavsingh6909.guardrail.service;

import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;

import io.github.abhinavsingh6909.guardrail.billing.BillingService;
import io.github.abhinavsingh6909.guardrail.billing.PricingEngine;
import io.github.abhinavsingh6909.guardrail.billing.TokenEstimator;

import io.github.abhinavsingh6909.guardrail.billing.BillingDtos.ChatUsage;
import io.github.abhinavsingh6909.guardrail.billing.PricingEngine.Charge;

import io.github.abhinavsingh6909.guardrail.dto.ChatRequest;
import io.github.abhinavsingh6909.guardrail.dto.ChatResponse;
import io.github.abhinavsingh6909.guardrail.provider.LlmProvider;
import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;

@Service
public class GatewayService {

    private final LlmProvider provider;
    private final TokenEstimator tokenEstimator;
    private final PricingEngine pricingEngine;
    private final BillingService billingService;

    public GatewayService(
            LlmProvider provider,
            TokenEstimator tokenEstimator,
            PricingEngine pricingEngine,
            BillingService billingService) {

        this.provider = provider;
        this.tokenEstimator = tokenEstimator;
        this.pricingEngine = pricingEngine;
        this.billingService = billingService;
    }

    public ChatResponse chat(
            TenantPrincipal principal,
            UUID requestId,
            ChatRequest request) {

        Objects.requireNonNull(principal);
        Objects.requireNonNull(requestId);

        int inputTokens = tokenEstimator.estimate(
            request.prompt()
        );

        String response = provider.generate(
            request.prompt()
        );

        int outputTokens = tokenEstimator.estimate(
            response
        );

        Charge charge = pricingEngine.calculate(
            inputTokens,
            outputTokens
        );

        billingService.recordUsage(
            requestId,
            principal,
            provider.name(),
            inputTokens,
            outputTokens,
            charge
        );

        ChatUsage usage = new ChatUsage(
            inputTokens,
            outputTokens,
            charge.costUsd(),
            true
        );

        return new ChatResponse(
            provider.name(),
            response,
            usage
        );
    }
}
