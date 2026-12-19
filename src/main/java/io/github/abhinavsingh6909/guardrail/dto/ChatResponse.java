package io.github.abhinavsingh6909.guardrail.dto;

import io.github.abhinavsingh6909.guardrail.billing.BillingDtos.ChatUsage;
import io.github.abhinavsingh6909.guardrail.cache.ResponseCache.Status;
import java.math.BigDecimal;

public record ChatResponse(
        String provider,
        String response,
        ChatUsage usage,
        Status cacheStatus,
        BigDecimal estimatedSavingsUsd,
        int providerAttempts,
        String primaryOutcome) {}
