package io.github.abhinavsingh6909.guardrail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.github.abhinavsingh6909.guardrail.security.ApiKeyGenerator;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.KeyIssued;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OnboardRequest;
import io.github.abhinavsingh6909.guardrail.tenant.TenantService;
import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "guardrail.admin.key=" + TenantSecurityTest.ADMIN_KEY)
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class TenantSecurityTest {

    static final String ADMIN_KEY =
            "0123456789abcdef0123456789abcdef" + "0123456789abcdef0123456789abcdef";

    private static final String CHAT_BODY = "{\"prompt\":\"Hello\"}";

    private static final String ORGANIZATION_BODY =
            """
        {
            "name": "Test Organization",
            "monthlyBudgetUsd": 100.00
        }
        """;

    @Autowired private MockMvc mockMvc;

    @Autowired private TenantService tenantService;

    @Autowired private ApiKeyGenerator keyGenerator;

    @Autowired private JdbcTemplate jdbc;

    @Autowired private JsonMapper jsonMapper;

    private KeyIssued createTenant(String name) {

        return tenantService.onboard(new OnboardRequest(name, new BigDecimal("100.000000")));
    }

    private KeyIssued readKey(MvcResult result) throws Exception {

        return jsonMapper.readValue(result.getResponse().getContentAsString(), KeyIssued.class);
    }

    @Test
    void tenantCredentialsMustBeExplicitHeaders() throws Exception {
        KeyIssued tenant = createTenant("Header Only Tenant");

        mockMvc.perform(
                        post("/api/v1/chat")
                                .cookie(new Cookie("X-API-Key", tenant.apiKey()))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(CHAT_BODY))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(
                        post("/api/v1/chat")
                                .param("X-API-Key", tenant.apiKey())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(CHAT_BODY))
                .andExpect(status().isUnauthorized());

        MvcResult result =
                mockMvc.perform(
                                post("/api/v1/chat")
                                        .header("X-API-Key", tenant.apiKey())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(CHAT_BODY))
                        .andExpect(status().isOk())
                        .andReturn();

        assertThat(result.getRequest().getSession(false)).isNull();
        assertThat(result.getResponse().getCookie("JSESSIONID")).isNull();
    }

    @Test
    void administratorCredentialsMustBeExplicitHeaders() throws Exception {
        mockMvc.perform(
                        post("/api/v1/admin/organizations")
                                .cookie(new Cookie("X-Admin-Key", ADMIN_KEY))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(ORGANIZATION_BODY))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(
                        post("/api/v1/admin/organizations")
                                .param("X-Admin-Key", ADMIN_KEY)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(ORGANIZATION_BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void sessionMustNotGrantAdministratorAccess() throws Exception {
        MockHttpSession session = new MockHttpSession();

        SecurityContextImpl context =
                new SecurityContextImpl(
                        UsernamePasswordAuthenticationToken.authenticated(
                                "guardrail-admin",
                                null,
                                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        session.setAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);

        mockMvc.perform(
                        post("/api/v1/admin/organizations")
                                .session(session)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(ORGANIZATION_BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void untrustedOriginMustNotReceiveCorsPermission() throws Exception {
        mockMvc.perform(
                        options("/api/v1/chat")
                                .header("Origin", "https://untrusted.example")
                                .header("Access-Control-Request-Method", "POST")
                                .header("Access-Control-Request-Headers", "X-API-Key"))
                .andExpect(status().is4xxClientError())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void statusShouldRemainPublic() throws Exception {

        mockMvc.perform(get("/api/v1/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void missingApiKeyShouldReturn401() throws Exception {

        mockMvc.perform(
                        post("/api/v1/chat")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(CHAT_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mockMvc.perform(post("/api/v1/chat").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidApiKeyShouldReturn401() throws Exception {

        String unknownKey = keyGenerator.generate();

        mockMvc.perform(
                        post("/api/v1/chat")
                                .header("X-API-Key", unknownKey)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(CHAT_BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void validApiKeyShouldAllowChatWithoutSession() throws Exception {

        KeyIssued tenant = createTenant("Valid Tenant");

        mockMvc.perform(
                        post("/api/v1/chat")
                                .header("X-API-Key", tenant.apiKey())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(CHAT_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("simulated"));

        mockMvc.perform(
                        post("/api/v1/chat")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(CHAT_BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void onboardingShouldRequireAdministrator() throws Exception {

        mockMvc.perform(
                        post("/api/v1/admin/organizations")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(ORGANIZATION_BODY))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(
                        post("/api/v1/admin/organizations")
                                .header("X-Admin-Key", "a".repeat(64))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(ORGANIZATION_BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tenantShouldNotCreateOrganizations() throws Exception {

        KeyIssued tenant = createTenant("Regular Tenant");

        mockMvc.perform(
                        post("/api/v1/admin/organizations")
                                .header("X-API-Key", tenant.apiKey())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(ORGANIZATION_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void administratorShouldNotActAsTenant() throws Exception {

        mockMvc.perform(
                        post("/api/v1/chat")
                                .header("X-Admin-Key", ADMIN_KEY)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(CHAT_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    void onboardingShouldStoreOnlyKeyHash() throws Exception {

        MvcResult result =
                mockMvc.perform(
                                post("/api/v1/admin/organizations")
                                        .header("X-Admin-Key", ADMIN_KEY)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(ORGANIZATION_BODY))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.apiKey").isString())
                        .andReturn();

        KeyIssued issued = readKey(result);

        assertThat(keyGenerator.isValidFormat(issued.apiKey())).isTrue();

        String storedHash =
                jdbc.queryForObject(
                        """
            SELECT key_hash
            FROM api_keys
            WHERE id = ?
            """,
                        String.class,
                        issued.apiKeyId());

        assertThat(storedHash)
                .hasSize(64)
                .isEqualTo(keyGenerator.hash(issued.apiKey()))
                .isNotEqualTo(issued.apiKey());

        assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");

        assertThat(issued.toString()).doesNotContain(issued.apiKey());
    }

    @Test
    void organizationIdentityMustComeFromApiKey() throws Exception {

        KeyIssued first = createTenant("Organization A");

        KeyIssued second = createTenant("Organization B");

        mockMvc.perform(
                        get("/api/v1/organization")
                                .header("X-API-Key", first.apiKey())
                                .header("X-Organization-Id", second.organizationId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organizationId").value(first.organizationId().toString()))
                .andExpect(jsonPath("$.name").value("Organization A"));

        mockMvc.perform(get("/api/v1/organization").header("X-API-Key", second.apiKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organizationId").value(second.organizationId().toString()));
    }

    @Test
    void tenantShouldCreateAnotherKey() throws Exception {

        KeyIssued tenant = createTenant("Key Owner");

        MvcResult result =
                mockMvc.perform(
                                post("/api/v1/keys")
                                        .header("X-API-Key", tenant.apiKey())
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                        {"label":"secondary-key"}
                        """))
                        .andExpect(status().isCreated())
                        .andReturn();

        KeyIssued secondKey = readKey(result);

        assertThat(secondKey.organizationId()).isEqualTo(tenant.organizationId());

        assertThat(secondKey.apiKey()).isNotEqualTo(tenant.apiKey());

        mockMvc.perform(
                        post("/api/v1/chat")
                                .header("X-API-Key", secondKey.apiKey())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(CHAT_BODY))
                .andExpect(status().isOk());
    }

    @Test
    void tenantMustNotRevokeAnotherTenantsKey() throws Exception {

        KeyIssued first = createTenant("Owner A");

        KeyIssued second = createTenant("Owner B");

        mockMvc.perform(
                        delete("/api/v1/keys/{keyId}", second.apiKeyId())
                                .header("X-API-Key", first.apiKey()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        mockMvc.perform(
                        post("/api/v1/chat")
                                .header("X-API-Key", second.apiKey())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(CHAT_BODY))
                .andExpect(status().isOk());
    }

    @Test
    void revokedApiKeyShouldNoLongerAuthenticate() throws Exception {

        KeyIssued tenant = createTenant("Revocation Test");

        mockMvc.perform(
                        delete("/api/v1/keys/{keyId}", tenant.apiKeyId())
                                .header("X-API-Key", tenant.apiKey()))
                .andExpect(status().isNoContent());

        mockMvc.perform(
                        post("/api/v1/chat")
                                .header("X-API-Key", tenant.apiKey())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(CHAT_BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void ambiguousCredentialsShouldBeRejected() throws Exception {

        KeyIssued tenant = createTenant("Ambiguous Test");

        mockMvc.perform(
                        post("/api/v1/chat")
                                .header("X-API-Key", tenant.apiKey())
                                .header("X-Admin-Key", ADMIN_KEY)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(CHAT_BODY))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(
                        post("/api/v1/chat")
                                .header("X-API-Key", tenant.apiKey(), keyGenerator.generate())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(CHAT_BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void negativeOrganizationBudgetShouldBeRejected() throws Exception {

        mockMvc.perform(
                        post("/api/v1/admin/organizations")
                                .header("X-Admin-Key", ADMIN_KEY)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                        {
                            "name": "Invalid Organization",
                            "monthlyBudgetUsd": -100
                        }
                        """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void invalidCredentialsMustNotLeak(CapturedOutput output) throws Exception {

        String marker = "CONFIDENTIAL_API_KEY_TEST";

        MvcResult result =
                mockMvc.perform(
                                post("/api/v1/chat")
                                        .header("X-API-Key", marker)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(CHAT_BODY))
                        .andExpect(status().isUnauthorized())
                        .andReturn();

        String requestId = result.getResponse().getHeader("X-Request-Id");

        assertThat(requestId).isNotBlank();

        assertThat(UUID.fromString(requestId)).isNotNull();

        jsonPath("$.requestId").value(requestId).match(result);

        assertThat(result.getResponse().getContentAsString()).doesNotContain(marker);

        assertThat(output.getAll())
                .contains("code=UNAUTHORIZED, requestId=" + requestId)
                .doesNotContain(marker);
    }
}
