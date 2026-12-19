package io.github.abhinavsingh6909.guardrail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OnboardRequest;
import io.github.abhinavsingh6909.guardrail.tenant.TenantService;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class GatewayErrorTest {

    @Autowired private MockMvc mockMvc;

    @Autowired private TenantService tenantService;

    private String apiKey;

    @BeforeEach
    void createTestTenant() {

        apiKey =
                tenantService
                        .onboard(
                                new OnboardRequest(
                                        "Gateway Error Test", new BigDecimal("100.000000")))
                        .apiKey();
    }

    @Test
    void requestsShouldReceiveUniqueServerGeneratedIds() throws Exception {

        MvcResult first =
                mockMvc.perform(get("/api/v1/status").header("X-Request-Id", "untrusted-client-id"))
                        .andExpect(status().isOk())
                        .andReturn();

        MvcResult second =
                mockMvc.perform(get("/api/v1/status")).andExpect(status().isOk()).andReturn();

        String firstId = first.getResponse().getHeader("X-Request-Id");

        String secondId = second.getResponse().getHeader("X-Request-Id");

        assertThat(firstId).isNotNull();
        assertThat(secondId).isNotNull();

        assertThat(UUID.fromString(firstId).toString()).isEqualTo(firstId);

        assertThat(UUID.fromString(secondId).toString()).isEqualTo(secondId);

        assertThat(firstId).isNotEqualTo("untrusted-client-id").isNotEqualTo(secondId);
    }

    @Test
    void blankPromptShouldReturnStructuredError() throws Exception {

        MvcResult result =
                mockMvc.perform(
                                post("/api/v1/chat")
                                        .header("X-API-Key", apiKey)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(
                                                """
                        {"prompt":" "}
                        """))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                        .andReturn();

        String requestId = result.getResponse().getHeader("X-Request-Id");

        assertThat(requestId).isNotNull();

        jsonPath("$.requestId").value(requestId).match(result);
    }

    @Test
    void oversizedPromptShouldNotLeakSensitiveContent(CapturedOutput output) throws Exception {

        String marker = "CONFIDENTIAL_VALIDATION_TEST";

        String body = "{\"prompt\":\"" + marker + "a".repeat(4001) + "\"}";

        MvcResult result =
                mockMvc.perform(
                                post("/api/v1/chat")
                                        .header("X-API-Key", apiKey)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                        .andReturn();

        String requestId = result.getResponse().getHeader("X-Request-Id");

        assertThat(requestId).isNotNull();

        jsonPath("$.requestId").value(requestId).match(result);

        assertThat(result.getResponse().getContentAsString()).doesNotContain(marker);

        assertThat(output.getAll())
                .contains("code=VALIDATION_FAILED, requestId=" + requestId)
                .doesNotContain(marker);
    }

    @Test
    void malformedJsonShouldNotLeakSensitiveContent(CapturedOutput output) throws Exception {

        String marker = "CONFIDENTIAL_JSON_TEST";

        String body = "{\"prompt\":\"" + marker;

        MvcResult result =
                mockMvc.perform(
                                post("/api/v1/chat")
                                        .header("X-API-Key", apiKey)
                                        .contentType(MediaType.APPLICATION_JSON)
                                        .content(body))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("INVALID_REQUEST_BODY"))
                        .andReturn();

        String requestId = result.getResponse().getHeader("X-Request-Id");

        assertThat(requestId).isNotNull();

        jsonPath("$.requestId").value(requestId).match(result);

        assertThat(result.getResponse().getContentAsString()).doesNotContain(marker);

        assertThat(output.getAll())
                .contains("code=INVALID_REQUEST_BODY, requestId=" + requestId)
                .doesNotContain(marker);
    }
}
