
package io.github.abhinavsingh6909.guardrail.security;

import java.io.IOException;
import java.util.UUID;

import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import io.github.abhinavsingh6909.guardrail.dto.ApiError;
import io.github.abhinavsingh6909.guardrail.filter.RequestIdFilter;

@Component
public class SecurityErrorWriter {

    private static final Logger logger =
        LoggerFactory.getLogger(SecurityErrorWriter.class);

    private final JsonMapper jsonMapper;

    public SecurityErrorWriter(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public void write(
            HttpServletResponse response,
            int status,
            String code,
            String message) throws IOException {

        String requestId =
            MDC.get(RequestIdFilter.REQUEST_ID);

        if (requestId == null) {
            requestId = UUID.randomUUID().toString();
        }

        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        response.setHeader(
            RequestIdFilter.HEADER_NAME,
            requestId
        );

        response.setHeader("Cache-Control", "no-store");

        if (status == 401) {
            response.setHeader(
                "WWW-Authenticate",
                "ApiKey realm=\"GuardRail\""
            );
        }

        logger.warn(
            "Request rejected: code={}, requestId={}",
            code, requestId
        );

        jsonMapper.writeValue(
            response.getOutputStream(),
            new ApiError(code, message, requestId)
        );
    }
}
