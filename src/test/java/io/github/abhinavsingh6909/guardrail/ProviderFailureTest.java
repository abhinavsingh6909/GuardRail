
package io.github.abhinavsingh6909.guardrail;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import org.springframework.core.MethodParameter;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import io.github.abhinavsingh6909.guardrail.billing.BillingService;
import io.github.abhinavsingh6909.guardrail.billing.PricingEngine;
import io.github.abhinavsingh6909.guardrail.billing.TokenEstimator;

import io.github.abhinavsingh6909.guardrail.controller.GatewayController;
import io.github.abhinavsingh6909.guardrail.exception.GlobalExceptionHandler;
import io.github.abhinavsingh6909.guardrail.exception.ProviderException;
import io.github.abhinavsingh6909.guardrail.filter.RequestIdFilter;
import io.github.abhinavsingh6909.guardrail.provider.SimulatedLlmProvider;
import io.github.abhinavsingh6909.guardrail.provider.SimulationMode;
import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;
import io.github.abhinavsingh6909.guardrail.service.GatewayService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.ArgumentMatchers.*;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProviderFailureTest {

    private BillingService billingService;

    private MockMvc createMockMvc(SimulationMode mode) {

        SimulatedLlmProvider provider =
            new SimulatedLlmProvider(mode, 0);

        billingService = mock(BillingService.class);

        PricingEngine pricingEngine =
            new PricingEngine(
                new BigDecimal("1.000000"),
                new BigDecimal("2.000000")
            );

        GatewayService service =
            new GatewayService(
                provider,
                new TokenEstimator(),
                pricingEngine,
                billingService
            );

        GatewayController controller =
            new GatewayController(service);

        TenantPrincipal principal =
            new TenantPrincipal(
                UUID.randomUUID(),
                UUID.randomUUID()
            );

        HandlerMethodArgumentResolver resolver =
            new HandlerMethodArgumentResolver() {

                @Override
                public boolean supportsParameter(
                        MethodParameter parameter) {

                    return parameter.getParameterType()
                        .equals(TenantPrincipal.class);
                }

                @Override
                public Object resolveArgument(
                        MethodParameter parameter,
                        ModelAndViewContainer container,
                        NativeWebRequest request,
                        WebDataBinderFactory factory) {

                    return principal;
                }
            };

        return MockMvcBuilders
            .standaloneSetup(controller)
            .setCustomArgumentResolvers(resolver)
            .setControllerAdvice(
                new GlobalExceptionHandler()
            )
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

        verifyNoInteractions(billingService);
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

        verifyNoInteractions(billingService);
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
            )
        ).isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() ->
            new SimulatedLlmProvider(
                SimulationMode.SUCCESS, 10001
            )
        ).isInstanceOf(IllegalArgumentException.class);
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
                provider.generate("Hello")
            )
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

    @Test
    void billingConstraintFailureShouldReturn500()
            throws Exception {

        MockMvc mvc = createMockMvc(
            SimulationMode.SUCCESS
        );

        doThrow(new DataIntegrityViolationException(
            "CONFIDENTIAL_DATABASE_TEST"
        )).when(billingService).recordUsage(
            any(),
            any(),
            anyString(),
            anyInt(),
            anyInt(),
            any()
        );

        MvcResult result = mvc.perform(
                post("/api/v1/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"prompt":"Hello"}
                        """))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.code")
                .value("DATABASE_OPERATION_FAILED"))
            .andReturn();

        assertThat(
            result.getResponse().getContentAsString()
        ).doesNotContain(
            "CONFIDENTIAL_DATABASE_TEST"
        );
    }

    @Test
    void billingUnavailableShouldReturn503()
            throws Exception {

        MockMvc mvc = createMockMvc(
            SimulationMode.SUCCESS
        );

        doThrow(new DataAccessResourceFailureException(
            "Database connection failed"
        )).when(billingService).recordUsage(
            any(),
            any(),
            anyString(),
            anyInt(),
            anyInt(),
            any()
        );

        mvc.perform(
                post("/api/v1/chat")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"prompt":"Hello"}
                        """))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code")
                .value("DATABASE_UNAVAILABLE"));
    }
}
