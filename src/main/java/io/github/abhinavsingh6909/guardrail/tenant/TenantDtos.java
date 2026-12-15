
package io.github.abhinavsingh6909.guardrail.tenant;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class TenantDtos {

    private TenantDtos() {
    }

    public record OnboardRequest(

        @NotBlank
        @Size(max = 120)
        String name,

        @NotNull
        @DecimalMin("0.000000")
        @Digits(integer = 13, fraction = 6)
        BigDecimal monthlyBudgetUsd

    ) {
    }

    public record CreateKeyRequest(

        @NotBlank
        @Size(max = 100)
        String label

    ) {
    }

    public record OrganizationResponse(
        UUID organizationId,
        String name,
        BigDecimal monthlyBudgetUsd
    ) {
    }

    public record KeyIssued(
        UUID organizationId,
        UUID apiKeyId,
        String apiKey
    ) {

        @Override
        public String toString() {

            return "KeyIssued[organizationId="
                + organizationId
                + ", apiKeyId=" + apiKeyId
                + ", apiKey=REDACTED]";
        }
    }
}
