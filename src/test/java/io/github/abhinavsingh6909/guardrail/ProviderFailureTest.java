
package io.github.abhinavsingh6909.guardrail;

import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import io.github.abhinavsingh6909.guardrail.controller.GatewayController;
import io.github.abhinavsingh6909.guardrail.exception.GlobalExceptionHandler;
import io.github.abhinavsingh6909.guardrail.exception.ProviderException;
import io.github.abhinavsingh6909.guardrail.filter.RequestIdFilter;
import io.github.abhinavsingh6909.guardrail.provider.SimulatedLlmProvider;
import io.github.abhinavsingh6909.guardrail.provider.SimulationMode;
import io.github.abhinavsingh6909.guardrail.service.GatewayService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class ProviderFailureTest {

    private MockMvc createMockMvc(SimulationMode mode) {

        SimulatedLlmProvider provider =
            new SimulatedLlmProvider(mode, 0);

        GatewayService service =
            new GatewayService(provider);

        GatewayController controller =
            new GatewayController(service);

        return MockMvcBuilders
            .standaloneSetup(controller)
            .setControllerAdvice(new GlobalExceptionHandler())
            .addFilters(new RequestIdFilter())
            .build();
    }

    @Test
    void unavailableProviderShouldReturn503()
            throws Exception {

        MockMvc mvc = createMockMvc(
            SimulationMode.UNAVAILABLE
        );

        MvcResult result = mvc.perform(
                post("/api/v1/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"prompt":"Hello"}
                        """))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code")
                .value("PROVIDER_UNAVAILABLE"))
            .andReturn();

        String requestId =
            result.getResponse().getHeader("X-Request-Id");

        assertThat(requestId).isNotBlank();

        jsonPath("$.requestId")
            .value(requestId)
            .match(result);
    }

    @Test
    void rateLimitedProviderShouldReturn503()
            throws Exception {

        MockMvc mvc = createMockMvc(
            SimulationMode.RATE_LIMITED
        );

        mvc.perform(
                post("/api/v1/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"prompt":"Hello"}
                        """))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code")
                .value("PROVIDER_RATE_LIMITED"));
    }

    @Test
    void successfulProviderShouldReturnResponse() {

        SimulatedLlmProvider provider =
            new SimulatedLlmProvider(
                SimulationMode.SUCCESS, 1
            );

        assertThat(provider.generate("Hello"))
            .isEqualTo("Simulated response for: Hello");
    }

    @Test
    void invalidDelayShouldBeRejected() {

        assertThatThrownBy(() ->
            new SimulatedLlmProvider(
                SimulationMode.SUCCESS, -1
            ))
            .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() ->
            new SimulatedLlmProvider(
                SimulationMode.SUCCESS, 10001
            ))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void interruptionShouldPreserveInterruptStatus() {

        SimulatedLlmProvider provider =
            new SimulatedLlmProvider(
                SimulationMode.SUCCESS, 100
            );

        Thread.currentThread().interrupt();

        try {

            assertThatThrownBy(() ->
                provider.generate("Hello"))
                .isInstanceOf(ProviderException.class)
                .satisfies(exception ->
                    assertThat(
                        ((ProviderException) exception)
                            .getReason()
                    ).isEqualTo(
                        ProviderException.Reason.INTERRUPTED
                    )
                );

            assertThat(
                Thread.currentThread().isInterrupted()
            ).isTrue();

        } finally {
            Thread.interrupted();
        }
    }
}
