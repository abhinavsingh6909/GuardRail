package io.github.abhinavsingh6909.guardrail.observability;

import static org.junit.jupiter.api.Assertions.*;

import io.github.abhinavsingh6909.guardrail.cache.ResponseCache.Status;
import io.github.abhinavsingh6909.guardrail.dto.ChatResponse;
import io.github.abhinavsingh6909.guardrail.filter.ChatMetricsFilter;
import jakarta.servlet.ServletException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ChatMetricsFilterTest {
    @Test
    void otherPathsAndMethodsAreNotCounted() throws Exception {
        var filter = new ChatMetricsFilter();
        for (var request :
                new MockHttpServletRequest[] {
                    new MockHttpServletRequest("GET", "/api/v1/chat"),
                    new MockHttpServletRequest("GET", "/api/v1/admin/metrics"),
                    new MockHttpServletRequest("POST", "/random-user-path")
                }) {
            filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {});
        }
        assertEquals(0L, filter.snapshot().completed());
    }

    @Test
    void escapingExceptionCountsOnceAsServerFailureAndReleasesActiveGauge() {
        var filter = new ChatMetricsFilter();
        var request = new MockHttpServletRequest("POST", "/api/v1/chat");
        assertThrows(
                ServletException.class,
                () ->
                        filter.doFilter(
                                request,
                                new MockHttpServletResponse(),
                                (req, res) -> {
                                    throw new ServletException("deliberate test");
                                }));
        var snapshot = filter.snapshot();
        assertEquals(1L, snapshot.completed());
        assertEquals(0L, snapshot.inFlight());
        assertEquals(1L, snapshot.statusCounts().get(ChatMetrics.Status.HTTP_500).longValue());
    }

    @Test
    void routeMetadataDistinguishesHitPrimaryFallbackAndCircuitSkip() {
        assertEquals(
                ChatMetrics.Route.CACHE, classify("simulated", Status.HIT, 0, "NOT_ATTEMPTED"));
        assertEquals(ChatMetrics.Route.PRIMARY, classify("simulated", Status.MISS, 1, "SUCCESS"));
        assertEquals(
                ChatMetrics.Route.FALLBACK,
                classify("simulated-fallback", Status.BYPASS, 2, "UNAVAILABLE"));
        assertEquals(
                ChatMetrics.Route.CIRCUIT_SKIP_FALLBACK,
                classify("simulated-fallback", Status.BYPASS, 1, "CIRCUIT_OPEN"));
    }

    private ChatMetrics.Route classify(String provider, Status cache, int attempts, String reason) {
        return ChatMetricsFilter.observation(
                        new ChatResponse(
                                provider,
                                "not retained",
                                null,
                                cache,
                                BigDecimal.ZERO,
                                attempts,
                                reason))
                .route();
    }
}
