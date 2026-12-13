
package io.github.abhinavsingh6909.guardrail.dto;

public record ApiError(
    String code,
    String message,
    String requestId
) {
}
