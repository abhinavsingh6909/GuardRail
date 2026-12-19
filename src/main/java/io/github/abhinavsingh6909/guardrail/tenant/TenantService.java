package io.github.abhinavsingh6909.guardrail.tenant;

import io.github.abhinavsingh6909.guardrail.security.ApiKeyGenerator;
import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.KeyIssued;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OnboardRequest;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OrganizationResponse;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TenantService {

    private final JdbcTemplate jdbc;
    private final ApiKeyGenerator keyGenerator;

    public TenantService(JdbcTemplate jdbc, ApiKeyGenerator keyGenerator) {

        this.jdbc = jdbc;
        this.keyGenerator = keyGenerator;
    }

    @Transactional
    public KeyIssued onboard(OnboardRequest request) {

        UUID organizationId = UUID.randomUUID();

        jdbc.update(
                """
            INSERT INTO organizations
                (id, name, monthly_budget_usd)
            VALUES (?, ?, ?)
            """,
                organizationId,
                request.name().strip(),
                request.monthlyBudgetUsd());

        return issueKey(organizationId, "initial-key");
    }

    // All key mutations for an existing organization acquire the same row lock.
    // A previously authenticated caller must still own an active key after waiting.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public KeyIssued createKey(TenantPrincipal principal, String label) {
        lockOrganization(principal.organizationId());
        requireActive(principal);
        return issueKey(principal.organizationId(), label.strip());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public KeyIssued recoverKey(UUID organizationId) {
        lockOrganization(organizationId);
        // A separate statement after locking sees prior committed mutations.
        Boolean activeKeys =
                jdbc.queryForObject(
                        """
            SELECT EXISTS (
                SELECT 1 FROM api_keys WHERE organization_id = ? AND revoked_at IS NULL
            )
            """,
                        Boolean.class,
                        organizationId);
        if (!Boolean.FALSE.equals(activeKeys)) {
            throw new ActiveKeysExistException();
        }
        return issueKey(organizationId, "recovery-key");
    }

    private void lockOrganization(UUID organizationId) {
        jdbc
                .query(
                        """
            SELECT id FROM organizations WHERE id = ? FOR UPDATE
            """,
                        (rs, rowNum) -> rs.getObject(1, UUID.class),
                        organizationId)
                .stream()
                .findFirst()
                .orElseThrow(ResourceNotFoundException::new);
    }

    private void requireActive(TenantPrincipal principal) {
        Boolean active =
                jdbc.queryForObject(
                        """
            SELECT EXISTS (
                SELECT 1 FROM api_keys WHERE organization_id = ? AND id = ? AND revoked_at IS NULL
            )
            """,
                        Boolean.class,
                        principal.organizationId(),
                        principal.apiKeyId());
        if (!Boolean.TRUE.equals(active)) {
            throw new InactiveCredentialException();
        }
    }

    private KeyIssued issueKey(UUID organizationId, String label) {

        UUID apiKeyId = UUID.randomUUID();

        String rawKey = keyGenerator.generate();

        String keyHash = keyGenerator.hash(rawKey);

        jdbc.update(
                """
            INSERT INTO api_keys
                (id, organization_id, key_hash, label)
            VALUES (?, ?, ?, ?)
            """,
                apiKeyId,
                organizationId,
                keyHash,
                label);

        return new KeyIssued(organizationId, apiKeyId, rawKey);
    }

    public Optional<TenantPrincipal> authenticate(String rawKey) {

        if (!keyGenerator.isValidFormat(rawKey)) {
            return Optional.empty();
        }

        String keyHash = keyGenerator.hash(rawKey);

        return jdbc
                .query(
                        """
            SELECT id, organization_id
            FROM api_keys
            WHERE key_hash = ?
              AND revoked_at IS NULL
            """,
                        (rs, rowNum) ->
                                new TenantPrincipal(
                                        rs.getObject("organization_id", UUID.class),
                                        rs.getObject("id", UUID.class)),
                        keyHash)
                .stream()
                .findFirst();
    }

    public OrganizationResponse getOrganization(UUID organizationId) {

        return jdbc
                .query(
                        """
            SELECT id, name, monthly_budget_usd
            FROM organizations
            WHERE id = ?
            """,
                        (rs, rowNum) ->
                                new OrganizationResponse(
                                        rs.getObject("id", UUID.class),
                                        rs.getString("name"),
                                        rs.getBigDecimal("monthly_budget_usd")),
                        organizationId)
                .stream()
                .findFirst()
                .orElseThrow(ResourceNotFoundException::new);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void revokeKey(TenantPrincipal principal, UUID apiKeyId) {
        UUID organizationId = principal.organizationId();
        lockOrganization(organizationId);
        requireActive(principal);
        // Revoking the final active key is allowed. A compromised final key
        // need not remain active; administrator-assisted recovery is explicit.

        int updated =
                jdbc.update(
                        """
            UPDATE api_keys
            SET revoked_at = CURRENT_TIMESTAMP
            WHERE id = ?
              AND organization_id = ?
              AND revoked_at IS NULL
            """,
                        apiKeyId,
                        organizationId);

        if (updated == 0) {
            throw new ResourceNotFoundException();
        }
    }

    public static class ActiveKeysExistException extends RuntimeException {}

    public static class InactiveCredentialException extends RuntimeException {}

    public static class ResourceNotFoundException extends RuntimeException {

        public ResourceNotFoundException() {
            super("Resource not found");
        }
    }
}
