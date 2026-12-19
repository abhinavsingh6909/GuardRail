package io.github.abhinavsingh6909.guardrail.filter;

import io.github.abhinavsingh6909.guardrail.dto.ChatResponse;
import io.github.abhinavsingh6909.guardrail.observability.ChatMetrics;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class ChatMetricsFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(ChatMetricsFilter.class);
    public static final String OBSERVATION = ChatMetricsFilter.class.getName() + ".observation";
    public static final String ERROR_CODE = ChatMetricsFilter.class.getName() + ".errorCode";
    private final ChatMetrics metrics = new ChatMetrics();

    public ChatMetrics.Snapshot snapshot() {
        return metrics.snapshot();
    }

    // Only the exact synchronous chat endpoint is counted, before security.
    // No arbitrary URL, query parameter, credential or tenant label is retained.
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod())
                || !(request.getContextPath() + "/api/v1/chat").equals(request.getRequestURI());
    }

    public static ChatMetrics.Observation observation(ChatResponse result) {
        var cache = ChatMetrics.Cache.valueOf(result.cacheStatus().name());
        var route =
                switch (cache) {
                    case HIT -> ChatMetrics.Route.CACHE;
                    default ->
                            "simulated-fallback".equals(result.provider())
                                    ? ("CIRCUIT_OPEN".equals(result.primaryOutcome())
                                            ? ChatMetrics.Route.CIRCUIT_SKIP_FALLBACK
                                            : ChatMetrics.Route.FALLBACK)
                                    : ChatMetrics.Route.PRIMARY;
                };
        return new ChatMetrics.Observation(cache, route, result.providerAttempts());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long start = System.nanoTime();
        boolean completedNormally = false;
        metrics.begin();
        try {
            chain.doFilter(request, response);
            completedNormally = true;
        } finally {
            int status = completedNormally ? response.getStatus() : 500;
            long elapsed = System.nanoTime() - start;
            var observation = (ChatMetrics.Observation) request.getAttribute(OBSERVATION);
            var errorCode = (String) request.getAttribute(ERROR_CODE);
            boolean virtual = Thread.currentThread().isVirtual();
            metrics.finish(status, elapsed, virtual, observation, errorCode);
            // Correlation belongs in logs, never in metric labels. No request body,
            // response text, authentication data, exception message or URI is logged.
            log.debug(
                    "Chat completed: requestId={}, status={}, elapsedMs={}, virtualThread={}",
                    MDC.get(RequestIdFilter.REQUEST_ID),
                    status,
                    elapsed / 1_000_000.0,
                    virtual);
        }
    }
}
