
package io.github.abhinavsingh6909.guardrail.tenant;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.abhinavsingh6909.guardrail.security.ApiKeyGenerator;
import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;

import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OnboardRequest;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OrganizationResponse;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.KeyIssued;

@Service
public class TenantService {

    private final JdbcTemplate jdbc;
    private final ApiKeyGenerator keyGenerator;

    public TenantService(
            JdbcTemplate jdbc,
            ApiKeyGenerator keyGenerator) {

        this.jdbc = jdbc;
        this.keyGenerator = keyGenerator;
    }

    @Transactional
    public KeyIssued onboard(OnboardRequest request) {

        UUID organizationId = UUID.randomUUID();

        jdbc.update("""
            INSERT INTO organizations
                (id, name, monthly_budget_usd)
            VALUES (?, ?, ?)
            """,
            organizationId,
            request.name().strip(),
            request.monthlyBudgetUsd()
        );

        return issueKey(
            organizationId,
            "initial-key"
        );
    }

    @Transactional
    public KeyIssued createKey(
            UUID organizationId,
            String label) {

        return issueKey(
            organizationId,
            label.strip()
        );
    }

    private KeyIssued issueKey(
            UUID organizationId,
            String label) {

        UUID apiKeyId = UUID.randomUUID();

        String rawKey = keyGenerator.generate();

        String keyHash = keyGenerator.hash(rawKey);

        jdbc.update("""
            INSERT INTO api_keys
                (id, organization_id, key_hash, label)
            VALUES (?, ?, ?, ?)
            """,
            apiKeyId,
            organizationId,
            keyHash,
            label
        );

        return new KeyIssued(
            organizationId,
            apiKeyId,
            rawKey
        );
    }

    public Optional<TenantPrincipal> authenticate(
            String rawKey) {

        if (!keyGenerator.isValidFormat(rawKey)) {
            return Optional.empty();
        }

        String keyHash = keyGenerator.hash(rawKey);

        return jdbc.query("""
            SELECT id, organization_id
            FROM api_keys
            WHERE key_hash = ?
              AND revoked_at IS NULL
            """,
            (rs, rowNum) -> new TenantPrincipal(
                rs.getObject(
                    "organization_id", UUID.class
                ),
                rs.getObject("id", UUID.class)
            ),
            keyHash
        ).stream().findFirst();
    }

    public OrganizationResponse getOrganization(
            UUID organizationId) {

        return jdbc.query("""
            SELECT id, name, monthly_budget_usd
            FROM organizations
            WHERE id = ?
            """,
            (rs, rowNum) -> new OrganizationResponse(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getBigDecimal("monthly_budget_usd")
            ),
            organizationId
        ).stream()
            .findFirst()
            .orElseThrow(ResourceNotFoundException::new);
    }

    @Transactional
    public void revokeKey(
            UUID organizationId,
            UUID apiKeyId) {

        int updated = jdbc.update("""
            UPDATE api_keys
            SET revoked_at = CURRENT_TIMESTAMP
            WHERE id = ?
              AND organization_id = ?
              AND revoked_at IS NULL
            """,
            apiKeyId,
            organizationId
        );

        if (updated == 0) {
            throw new ResourceNotFoundException();
        }
    }

    public static class ResourceNotFoundException
            extends RuntimeException {

        public ResourceNotFoundException() {
            super("Resource not found");
        }
    }
}
