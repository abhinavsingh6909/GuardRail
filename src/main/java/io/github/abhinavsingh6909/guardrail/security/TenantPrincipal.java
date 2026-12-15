
package io.github.abhinavsingh6909.guardrail.security;

import java.util.UUID;

public record TenantPrincipal(
    UUID organizationId,
    UUID apiKeyId
) {
}
