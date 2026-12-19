package io.github.abhinavsingh6909.guardrail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.github.abhinavsingh6909.guardrail.exception.GlobalExceptionHandler;
import io.github.abhinavsingh6909.guardrail.filter.RequestIdFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@ExtendWith(OutputCaptureExtension.class)
class UnexpectedFailureTest {
    private static final String MARKER = "SECRET_UNEXPECTED_EXCEPTION_MARKER";

    @RestController
    static class FailingController {
        @GetMapping("/fail")
        String fail() {
            throw new IllegalStateException(MARKER);
        }
    }

    @Test
    void unexpectedRuntimeFailureUsesSafe500AndCorrelatedLog(CapturedOutput output)
            throws Exception {
        var mvc =
                MockMvcBuilders.standaloneSetup(new FailingController())
                        .setControllerAdvice(new GlobalExceptionHandler())
                        .addFilters(new RequestIdFilter())
                        .build();
        var response =
                mvc.perform(get("/fail"))
                        .andExpect(status().isInternalServerError())
                        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                        .andReturn()
                        .getResponse();
        String requestId = response.getHeader("X-Request-Id");
        assertThat(requestId).isNotBlank();
        assertThat(response.getContentAsString()).contains(requestId).doesNotContain(MARKER);
        // The controller-advice log is the contract; bare MockMvc logging is
        // not configured by Boot's full application context in this test.
        assertThat(output.getAll()).doesNotContain(MARKER);
    }
}
