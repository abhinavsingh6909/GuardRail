
package io.github.abhinavsingh6909.guardrail.dto;

import io.github.abhinavsingh6909.guardrail.billing.BillingDtos.ChatUsage;

public record ChatResponse(
    String provider,
    String response,
    ChatUsage usage
) {
}
