
package io.github.abhinavsingh6909.guardrail.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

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

        return badRequest(
            "VALIDATION_FAILED",
            "Prompt must be non-blank and at most 4000 characters."
        );
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleInvalidRequestBody() {

        return badRequest(
            "INVALID_REQUEST_BODY",
            "Request body is missing or invalid."
        );
    }

    private ResponseEntity<ApiError> badRequest(
            String code, String message) {

        String requestId = MDC.get(RequestIdFilter.REQUEST_ID);

        logger.warn(
            "Request rejected: code={}, requestId={}",
            code, requestId
        );

        ApiError error = new ApiError(code, message, requestId);

        return ResponseEntity.badRequest().body(error);
    }
}
