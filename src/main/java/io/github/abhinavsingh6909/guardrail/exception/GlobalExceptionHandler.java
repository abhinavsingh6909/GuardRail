
package io.github.abhinavsingh6909.guardrail.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import io.github.abhinavsingh6909.guardrail.dto.ApiError;
import io.github.abhinavsingh6909.guardrail.filter.RequestIdFilter;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger logger =
        LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidationError() {

        return error(
            HttpStatus.BAD_REQUEST,
            "VALIDATION_FAILED",
            "Prompt must be non-blank and at most 4000 characters."
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleInvalidRequestBody() {

        return error(
            HttpStatus.BAD_REQUEST,
            "INVALID_REQUEST_BODY",
            "Request body is missing or invalid."
        );
    }

    @ExceptionHandler(ProviderException.class)
    public ResponseEntity<ApiError> handleProviderError(
            ProviderException exception) {

        return switch (exception.getReason()) {

            case RATE_LIMITED -> error(
                HttpStatus.SERVICE_UNAVAILABLE,
                "PROVIDER_RATE_LIMITED",
                "The upstream provider is currently rate limited."
            );

            case UNAVAILABLE -> error(
                HttpStatus.SERVICE_UNAVAILABLE,
                "PROVIDER_UNAVAILABLE",
                "The upstream provider is currently unavailable."
            );

            case INTERRUPTED -> error(
                HttpStatus.SERVICE_UNAVAILABLE,
                "PROVIDER_INTERRUPTED",
                "Provider processing was interrupted."
            );
        };
    }

    private ResponseEntity<ApiError> error(
            HttpStatus status,
            String code,
            String message) {

        String requestId = MDC.get(RequestIdFilter.REQUEST_ID);

        logger.warn(
            "Request rejected: code={}, requestId={}",
            code, requestId
        );

        ApiError error = new ApiError(code, message, requestId);

        return ResponseEntity.status(status).body(error);
    }
}
