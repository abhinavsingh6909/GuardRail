package io.github.abhinavsingh6909.guardrail.exception;

import io.github.abhinavsingh6909.guardrail.billing.BudgetService;
import io.github.abhinavsingh6909.guardrail.dto.ApiError;
import io.github.abhinavsingh6909.guardrail.dto.ChatRequest;
import io.github.abhinavsingh6909.guardrail.filter.ChatMetricsFilter;
import io.github.abhinavsingh6909.guardrail.filter.RequestIdFilter;
import io.github.abhinavsingh6909.guardrail.ratelimit.RateLimitService;
import io.github.abhinavsingh6909.guardrail.tenant.TenantService;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger logger = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidationError(
            MethodArgumentNotValidException exception) {
        boolean chatRequest = exception.getBindingResult().getTarget() instanceof ChatRequest;
        String message =
                chatRequest
                        ? "Prompt must be non-blank and at most 4000 characters."
                        : "One or more request fields are invalid.";
        return error(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", message);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleInvalidRequestBody() {
        return error(
                HttpStatus.BAD_REQUEST,
                "INVALID_REQUEST_BODY",
                "Request body is missing or invalid.");
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleInvalidParameter() {
        return error(
                HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", "A request parameter is invalid.");
    }

    @ExceptionHandler(TenantService.ResourceNotFoundException.class)
    public ResponseEntity<ApiError> handleResourceNotFound() {
        return error(
                HttpStatus.NOT_FOUND,
                "RESOURCE_NOT_FOUND",
                "The requested resource was not found.");
    }

    @ExceptionHandler(TenantService.ActiveKeysExistException.class)
    public ResponseEntity<ApiError> handleActiveKeysExist() {
        return error(
                HttpStatus.CONFLICT,
                "ACTIVE_KEYS_EXIST",
                "Recovery is available only when the organization has no active API keys.");
    }

    @ExceptionHandler(TenantService.InactiveCredentialException.class)
    public ResponseEntity<ApiError> handleInactiveCredential(HttpServletResponse response) {
        response.setHeader("WWW-Authenticate", "ApiKey realm=\"GuardRail\"");
        return error(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Missing or invalid credentials.");
    }

    @ExceptionHandler(RateLimitService.ExceededException.class)
    public ResponseEntity<ApiError> handleRateExceeded(
            RateLimitService.ExceededException exception, HttpServletResponse response) {
        if (exception.requestTooLarge()) {
            return error(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "TOKEN_LIMIT_EXCEEDED",
                    "This request exceeds the organization token quota even in an empty window.");
        }
        response.setHeader("Retry-After", Long.toString(exception.retryAfterSeconds()));
        return error(
                HttpStatus.TOO_MANY_REQUESTS,
                "RATE_LIMITED",
                "The organization rate limit has been reached.");
    }

    @ExceptionHandler(RateLimitService.UnavailableException.class)
    public ResponseEntity<ApiError> handleRateLimitUnavailable() {
        return error(
                HttpStatus.SERVICE_UNAVAILABLE,
                "RATE_LIMIT_UNAVAILABLE",
                "Rate limiting is temporarily unavailable.");
    }

    @ExceptionHandler(BudgetService.BudgetExceededException.class)
    public ResponseEntity<ApiError> handleBudgetExceeded() {
        return error(
                HttpStatus.TOO_MANY_REQUESTS,
                "BUDGET_EXCEEDED",
                "The organization has insufficient available monthly budget.");
    }

    @ExceptionHandler(BudgetService.InvalidReservationException.class)
    public ResponseEntity<ApiError> handleInvalidReservation() {
        return error(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "BUDGET_RESERVATION_INVALID",
                "The budget reservation could not be settled safely.");
    }

    @ExceptionHandler({
        DataAccessResourceFailureException.class,
        TransientDataAccessException.class,
        CannotCreateTransactionException.class
    })
    public ResponseEntity<ApiError> handleDatabaseUnavailable() {
        return error(
                HttpStatus.SERVICE_UNAVAILABLE,
                "DATABASE_UNAVAILABLE",
                "The database operation is temporarily unavailable.");
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    public ResponseEntity<ApiError> handleDatabaseError() {
        return error(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "DATABASE_OPERATION_FAILED",
                "The database operation could not be completed.");
    }

    @ExceptionHandler(ProviderException.class)
    public ResponseEntity<ApiError> handleProviderError(ProviderException exception) {
        return switch (exception.getReason()) {
            case RATE_LIMITED ->
                    error(
                            HttpStatus.SERVICE_UNAVAILABLE,
                            "PROVIDER_RATE_LIMITED",
                            "The upstream provider is currently rate limited.");
            case UNAVAILABLE ->
                    error(
                            HttpStatus.SERVICE_UNAVAILABLE,
                            "PROVIDER_UNAVAILABLE",
                            "The upstream provider is currently unavailable.");
            case INTERRUPTED ->
                    error(
                            HttpStatus.SERVICE_UNAVAILABLE,
                            "PROVIDER_INTERRUPTED",
                            "Provider processing was interrupted.");
            case TIMEOUT ->
                    error(
                            HttpStatus.GATEWAY_TIMEOUT,
                            "PROVIDER_TIMEOUT",
                            "The upstream provider did not respond before the deadline.");
            case CIRCUIT_OPEN ->
                    error(
                            HttpStatus.SERVICE_UNAVAILABLE,
                            "PROVIDER_CIRCUIT_OPEN",
                            "The upstream provider is temporarily isolated.");
            case CAPACITY_EXHAUSTED ->
                    error(
                            HttpStatus.SERVICE_UNAVAILABLE,
                            "PROVIDER_CAPACITY_EXHAUSTED",
                            "Provider execution capacity is temporarily exhausted.");
        };
    }

    // Do not serialize or log unexpected exception messages (they may include
    // input, credentials or DB implementation details). Keep security errors
    // under Spring Security and preserve known framework client-error statuses.
    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<ApiError> handleUnexpected(RuntimeException exception) {
        if (exception instanceof AccessDeniedException
                || exception instanceof AuthenticationException) {
            throw exception;
        }
        if (exception instanceof ErrorResponse frameworkError) {
            HttpStatus status = HttpStatus.resolve(frameworkError.getStatusCode().value());
            if (status != null && status.is4xxClientError()) {
                return error(status, "REQUEST_REJECTED", "The request could not be processed.");
            }
        }
        return error(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "The request could not be completed.");
    }

    private ResponseEntity<ApiError> error(HttpStatus status, String code, String message) {
        // Only server-defined error codes are attached to the current MVC request.
        // Direct unit calls may have no servlet request context.
        if (RequestContextHolder.getRequestAttributes()
                instanceof ServletRequestAttributes attributes) {
            attributes.getRequest().setAttribute(ChatMetricsFilter.ERROR_CODE, code);
        }
        String requestId = MDC.get(RequestIdFilter.REQUEST_ID);
        logger.warn("Request rejected: code={}, requestId={}", code, requestId);
        return ResponseEntity.status(status).body(new ApiError(code, message, requestId));
    }
}
