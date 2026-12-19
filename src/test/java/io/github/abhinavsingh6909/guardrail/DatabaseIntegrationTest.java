package io.github.abhinavsingh6909.guardrail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@Transactional
class DatabaseIntegrationTest {

    @Autowired private JdbcTemplate jdbc;

    private UUID createOrganization() {

        UUID organizationId = UUID.randomUUID();

        jdbc.update(
                """
            INSERT INTO organizations
                (id, name, monthly_budget_usd)
            VALUES (?, ?, ?)
            """,
                organizationId,
                "Test Organization",
                new BigDecimal("100.000000"));

        return organizationId;
    }

    private void createApiKey(UUID organizationId, String keyHash) {

        jdbc.update(
                """
            INSERT INTO api_keys
                (id, organization_id, key_hash, label)
            VALUES (?, ?, ?, ?)
            """,
                UUID.randomUUID(),
                organizationId,
                keyHash,
                "Test API Key");
    }

    @Test
    void flywayMigrationShouldBeApplied() {

        Long count =
                jdbc.queryForObject(
                        """
            SELECT COUNT(*)
            FROM flyway_schema_history
            WHERE version = '1'
              AND success = true
            """,
                        Long.class);

        assertThat(count).isEqualTo(1L);
    }

    @Test
    void organizationAndApiKeyShouldBeStored() {

        UUID organizationId = createOrganization();

        String keyHash = "a".repeat(64);

        createApiKey(organizationId, keyHash);

        BigDecimal budget =
                jdbc.queryForObject(
                        """
            SELECT monthly_budget_usd
            FROM organizations
            WHERE id = ?
            """,
                        BigDecimal.class,
                        organizationId);

        UUID storedOrganizationId =
                jdbc.queryForObject(
                        """
            SELECT organization_id
            FROM api_keys
            WHERE key_hash = ?
            """,
                        UUID.class,
                        keyHash);

        assertThat(budget).isEqualByComparingTo("100.000000");

        assertThat(storedOrganizationId).isEqualTo(organizationId);
    }

    @Test
    void duplicateApiKeyHashShouldBeRejected() {

        UUID firstOrganization = createOrganization();

        UUID secondOrganization = createOrganization();

        String duplicateHash = "b".repeat(64);

        createApiKey(firstOrganization, duplicateHash);

        assertThatThrownBy(() -> createApiKey(secondOrganization, duplicateHash))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void apiKeyForUnknownOrganizationShouldBeRejected() {

        UUID unknownOrganization = UUID.randomUUID();

        assertThatThrownBy(() -> createApiKey(unknownOrganization, "c".repeat(64)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void negativeBudgetShouldBeRejected() {

        assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        """
                INSERT INTO organizations
                    (id, name, monthly_budget_usd)
                VALUES (?, ?, ?)
                """,
                                        UUID.randomUUID(),
                                        "Invalid Organization",
                                        new BigDecimal("-1.000000")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void invalidApiKeyHashShouldBeRejected() {

        UUID organizationId = createOrganization();

        assertThatThrownBy(() -> createApiKey(organizationId, "invalid-hash"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
