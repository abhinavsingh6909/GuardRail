
package io.github.abhinavsingh6909.guardrail.filter;

import java.io.IOException;
import java.util.UUID;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID = "requestId";

    public static final String HEADER_NAME = "X-Request-Id";

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        String requestId = UUID.randomUUID().toString();

        String previousRequestId = MDC.get(REQUEST_ID);

        MDC.put(REQUEST_ID, requestId);

        request.setAttribute(REQUEST_ID, requestId);

        response.setHeader(HEADER_NAME, requestId);

        try {

            filterChain.doFilter(request, response);

        } finally {

            if (previousRequestId == null) {

                MDC.remove(REQUEST_ID);

            } else {

                MDC.put(REQUEST_ID, previousRequestId);
            }
        }
    }
}
