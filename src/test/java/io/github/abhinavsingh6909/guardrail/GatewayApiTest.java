
package io.github.abhinavsingh6909.guardrail;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OnboardRequest;
import io.github.abhinavsingh6909.guardrail.tenant.TenantService;

import org.springframework.context.annotation.Import;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;

import io.github.abhinavsingh6909.guardrail.tenant.TenantService;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OnboardRequest;

@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestConfiguration.class)
class GatewayApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
private TenantService tenantService;

private String apiKey;

@BeforeEach
void createTestTenant() {

    apiKey = tenantService.onboard(
        new OnboardRequest(
            "Gateway API Test",
            new BigDecimal("100.000000")
        )
    ).apiKey();
}

    @Test
    void statusEndpointShouldReturnOk() throws Exception {

        mockMvc.perform(get("/api/v1/status"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.service").value("GuardRail"))
            .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void validPromptShouldReturnResponse() throws Exception {

        mockMvc.perform(post("/api/v1/chat")
    .header("X-API-Key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"prompt":"Hello"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.provider").value("simulated"))
            .andExpect(jsonPath("$.response")
                .value("Simulated response for: Hello"));
    }

    @Test
    void blankPromptShouldReturnBadRequest() throws Exception {

        mockMvc.perform(post("/api/v1/chat")
    .header("X-API-Key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"prompt":"   "}
                    """))
            .andExpect(status().isBadRequest());
    }

    @Test
    void missingPromptShouldReturnBadRequest() throws Exception {

        mockMvc.perform(post("/api/v1/chat")
    .header("X-API-Key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void malformedJsonShouldReturnBadRequest() throws Exception {

        mockMvc.perform(post("/api/v1/chat")
    .header("X-API-Key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void oversizedPromptShouldReturnBadRequest() throws Exception {

        String body = "{\"prompt\":\"" + "a".repeat(4001) + "\"}";

        mockMvc.perform(post("/api/v1/chat")
    .header("X-API-Key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isBadRequest());
    }
}
