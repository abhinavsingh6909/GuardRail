package io.github.abhinavsingh6909.guardrail.security;

import io.github.abhinavsingh6909.guardrail.ratelimit.RateLimitService;
import io.github.abhinavsingh6909.guardrail.tenant.TenantService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class ApiKeyAuthenticationFilter extends OncePerRequestFilter {
    private final TenantService tenantService;
    private final SecurityErrorWriter errorWriter;
    private final RateLimitService rateLimiter;
    private final String adminKey;

    public ApiKeyAuthenticationFilter(
            TenantService tenantService,
            SecurityErrorWriter errorWriter,
            String adminKey,
            RateLimitService rateLimiter) {
        this.tenantService = tenantService;
        this.errorWriter = errorWriter;
        this.adminKey = adminKey;
        this.rateLimiter = rateLimiter;
        if (!adminKey.isEmpty() && !adminKey.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException(
                    "Admin key must contain 64 lowercase hexadecimal characters");
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "GET".equals(request.getMethod())
                && request.getRequestURI().equals(request.getContextPath() + "/api/v1/status");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        List<String> tenantKeys = Collections.list(request.getHeaders("X-API-Key"));
        List<String> adminKeys = Collections.list(request.getHeaders("X-Admin-Key"));

        // Use the socket peer, never a client-supplied forwarding header.
        // Even malformed, duplicated, and valid credentials share this source quota.
        if (!tenantKeys.isEmpty() || !adminKeys.isEmpty()) {
            try {
                rateLimiter.checkAuthentication(request.getRemoteAddr());
            } catch (RateLimitService.ExceededException e) {
                response.setHeader("Retry-After", Long.toString(e.retryAfterSeconds()));
                errorWriter.write(
                        response,
                        429,
                        "AUTH_RATE_LIMITED",
                        "Too many credential-bearing requests. Try again later.");
                return;
            } catch (RateLimitService.UnavailableException e) {
                errorWriter.write(
                        response,
                        503,
                        "RATE_LIMIT_UNAVAILABLE",
                        "Rate limiting is temporarily unavailable.");
                return;
            }
        }

        if (tenantKeys.size() + adminKeys.size() > 1) {
            errorWriter.write(response, 401, "UNAUTHORIZED", "Missing or invalid credentials.");
            return;
        }

        try {
            if (adminKeys.size() == 1 && isValidAdminKey(adminKeys.getFirst())) {
                setAuthentication("guardrail-admin", "ROLE_ADMIN");
            } else if (tenantKeys.size() == 1) {
                tenantService
                        .authenticate(tenantKeys.getFirst())
                        .ifPresent(principal -> setAuthentication(principal, "ROLE_TENANT"));
            }
        } catch (DataAccessResourceFailureException | TransientDataAccessException e) {
            errorWriter.write(
                    response,
                    503,
                    "DATABASE_UNAVAILABLE",
                    "Authentication service is temporarily unavailable.");
            return;
        } catch (DataAccessException e) {
            errorWriter.write(
                    response,
                    500,
                    "DATABASE_OPERATION_FAILED",
                    "Authentication could not be completed.");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean isValidAdminKey(String suppliedKey) {
        return !adminKey.isEmpty()
                && suppliedKey != null
                && suppliedKey.matches("[0-9a-f]{64}")
                && MessageDigest.isEqual(
                        adminKey.getBytes(StandardCharsets.UTF_8),
                        suppliedKey.getBytes(StandardCharsets.UTF_8));
    }

    private void setAuthentication(Object principal, String authority) {
        var authentication =
                UsernamePasswordAuthenticationToken.authenticated(
                        principal, null, List.of(new SimpleGrantedAuthority(authority)));
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
    }
}
