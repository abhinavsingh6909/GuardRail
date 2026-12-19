package io.github.abhinavsingh6909.guardrail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.github.abhinavsingh6909.guardrail.filter.BoundedBody;
import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.KeyIssued;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OnboardRequest;
import io.github.abhinavsingh6909.guardrail.tenant.TenantService;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
        properties = {
            "guardrail.admin.key=" + ReleaseHardeningIntegrationTest.ADMIN,
            "guardrail.cache.enabled=false",
            "guardrail.resilience.enabled=false",
            "guardrail.provider.mode=SUCCESS",
            "guardrail.provider.delay-ms=0",
            "guardrail.ratelimit.requests-per-minute=120",
            "guardrail.ratelimit.tokens-per-minute=120000",
            "guardrail.ratelimit.auth-requests-per-minute=600"
        })
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class ReleaseHardeningIntegrationTest {
    static final String ADMIN = "cdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcdcd";
    @Autowired MockMvc mvc;
    @Autowired TenantService tenants;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper mapper;

    private KeyIssued tenant() {
        return tenants.onboard(
                new OnboardRequest("Release " + UUID.randomUUID(), new BigDecimal("100")));
    }

    private String recoveryPath(UUID id) {
        return "/api/v1/admin/organizations/" + id + "/recovery-key";
    }

    private long count(String table, UUID id) {
        // Table names are fixed internal test constants, not user input.
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE organization_id = ?", Long.class, id);
    }

    @Test
    void authenticatedOversizedBodyIsRejectedWithoutBillingAndDoesNotLeak(CapturedOutput output)
            throws Exception {
        var tenant = tenant();
        String marker = "PRIVATE_BODY_" + UUID.randomUUID();
        String body = "{\"prompt\":\"" + marker + "x".repeat(BoundedBody.MAX_BYTES) + "\"}";
        var result =
                mvc.perform(
                                post("/api/v1/chat")
                                        .header("X-API-Key", tenant.apiKey())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body))
                        .andExpect(status().is(413))
                        .andExpect(jsonPath("$.code").value("REQUEST_BODY_TOO_LARGE"))
                        .andReturn();
        String id = result.getResponse().getHeader("X-Request-Id");
        assertThat(id).isNotBlank();
        assertThat(result.getResponse().getContentAsString()).contains(id).doesNotContain(marker);
        assertThat(output.getAll())
                .contains("code=REQUEST_BODY_TOO_LARGE, requestId=" + id)
                .doesNotContain(marker, tenant.apiKey());
        assertThat(count("billing_ledger", tenant.organizationId())).isZero();
        assertThat(count("budget_reservations", tenant.organizationId())).isZero();
    }

    @Test
    void anonymousOversizedBodyIsRejectedByAuthenticationBeforeBodyLimit() throws Exception {
        mvc.perform(
                        post("/api/v1/chat")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("x".repeat(BoundedBody.MAX_BYTES + 1)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void compressedBodyIsRejectedAndNormalJsonRemainsUsable() throws Exception {
        var tenant = tenant();
        mvc.perform(
                        post("/api/v1/chat")
                                .header("X-API-Key", tenant.apiKey())
                                .header("Content-Encoding", "gzip")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"prompt\":\"Hello\"}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_CONTENT_ENCODING"));
        assertThat(count("billing_ledger", tenant.organizationId())).isZero();
        mvc.perform(
                        post("/api/v1/chat")
                                .header("X-API-Key", tenant.apiKey())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"prompt\":\"Hello\"}"))
                .andExpect(status().isOk());
        assertThat(count("billing_ledger", tenant.organizationId())).isEqualTo(1L);
    }

    @Test
    void recoveryIsAdminOnlyAndCannotIssueKeyWhenActiveKeysExist() throws Exception {
        var tenant = tenant();
        String path = recoveryPath(tenant.organizationId());
        mvc.perform(post(path)).andExpect(status().isUnauthorized());
        mvc.perform(post(path).header("X-API-Key", tenant.apiKey()))
                .andExpect(status().isForbidden());
        mvc.perform(post(path).header("X-Admin-Key", ADMIN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACTIVE_KEYS_EXIST"));
        assertThat(count("api_keys", tenant.organizationId())).isEqualTo(1L);
        mvc.perform(post(recoveryPath(UUID.randomUUID())).header("X-Admin-Key", ADMIN))
                .andExpect(status().isNotFound());
    }

    @Test
    void revokedLastKeyCanBeRecoveredWithoutChangingOrganizationOrReactivatingOldKey()
            throws Exception {
        var tenant = tenant();
        mvc.perform(
                        delete("/api/v1/keys/" + tenant.apiKeyId())
                                .header("X-API-Key", tenant.apiKey()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/organization").header("X-API-Key", tenant.apiKey()))
                .andExpect(status().isUnauthorized());
        var result =
                mvc.perform(
                                post(recoveryPath(tenant.organizationId()))
                                        .header("X-Admin-Key", ADMIN))
                        .andExpect(status().isCreated())
                        .andReturn();
        assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
        var recovered =
                mapper.readValue(result.getResponse().getContentAsString(), KeyIssued.class);
        assertThat(recovered.organizationId()).isEqualTo(tenant.organizationId());
        assertThat(recovered.apiKey()).isNotEqualTo(tenant.apiKey());
        mvc.perform(get("/api/v1/organization").header("X-API-Key", recovered.apiKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organizationId").value(tenant.organizationId().toString()));
        mvc.perform(get("/api/v1/organization").header("X-API-Key", tenant.apiKey()))
                .andExpect(status().isUnauthorized());
        assertThat(count("api_keys", tenant.organizationId())).isEqualTo(2L);
        assertThat(count("billing_ledger", tenant.organizationId())).isZero();
    }

    @Test
    void concurrentRecoveryIssuesExactlyOneKeyAndStalePrincipalCannotCreateKeys() throws Exception {
        var tenant = tenant();
        var principal = new TenantPrincipal(tenant.organizationId(), tenant.apiKeyId());
        tenants.revokeKey(principal, tenant.apiKeyId());
        assertThrows(
                TenantService.InactiveCredentialException.class,
                () -> tenants.createKey(principal, "stale"));
        var gate = new CountDownLatch(1);
        java.util.concurrent.Callable<Boolean> recover =
                () -> {
                    if (!gate.await(5, TimeUnit.SECONDS))
                        throw new IllegalStateException("test start deadline");
                    try {
                        tenants.recoverKey(tenant.organizationId());
                        return true;
                    } catch (TenantService.ActiveKeysExistException expected) {
                        return false;
                    }
                };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(recover);
            var second = pool.submit(recover);
            gate.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS))
                    .isNotEqualTo(second.get(10, TimeUnit.SECONDS));
        }
        assertThat(
                        jdbc.queryForObject(
                                """
            SELECT COUNT(*) FROM api_keys WHERE organization_id = ? AND revoked_at IS NULL
            """,
                                Long.class,
                                tenant.organizationId()))
                .isEqualTo(1L);
        assertThat(count("api_keys", tenant.organizationId())).isEqualTo(2L);
    }
}
