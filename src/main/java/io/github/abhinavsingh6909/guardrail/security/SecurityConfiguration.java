package io.github.abhinavsingh6909.guardrail.security;

import io.github.abhinavsingh6909.guardrail.filter.RequestBodyLimitFilter;
import io.github.abhinavsingh6909.guardrail.ratelimit.RateLimitService;
import io.github.abhinavsingh6909.guardrail.tenant.TenantService;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfiguration {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            TenantService tenantService,
            SecurityErrorWriter errorWriter,
            RateLimitService rateLimiter,
            @Value("${guardrail.admin.key:}") String adminKey)
            throws Exception {

        ApiKeyAuthenticationFilter authenticationFilter =
                new ApiKeyAuthenticationFilter(tenantService, errorWriter, adminKey, rateLimiter);

        // Non-browser API: authentication requires explicit credential headers.
        // Cookies, sessions, form login and HTTP Basic are not authentication mechanisms.
        // Reassess CSRF protection before introducing browser-based authentication.
        http.csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(
                        session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(
                        errors ->
                                errors.authenticationEntryPoint(
                                                (request, response, exception) ->
                                                        errorWriter.write(
                                                                response,
                                                                401,
                                                                "UNAUTHORIZED",
                                                                "Missing or invalid credentials."))
                                        .accessDeniedHandler(
                                                (request, response, exception) ->
                                                        errorWriter.write(
                                                                response,
                                                                403,
                                                                "FORBIDDEN",
                                                                "Access is denied.")))
                .authorizeHttpRequests(
                        auth ->
                                auth.dispatcherTypeMatchers(DispatcherType.ERROR)
                                        .permitAll()
                                        .requestMatchers(HttpMethod.GET, "/api/v1/status")
                                        .permitAll()
                                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/metrics")
                                        .hasRole("ADMIN")
                                        .requestMatchers(
                                                HttpMethod.POST,
                                                "/api/v1/admin/organizations",
                                                "/api/v1/admin/organizations/{organizationId}/recovery-key")
                                        .hasRole("ADMIN")
                                        .requestMatchers(
                                                HttpMethod.POST, "/api/v1/chat", "/api/v1/keys")
                                        .hasRole("TENANT")
                                        .requestMatchers(
                                                HttpMethod.GET,
                                                "/api/v1/organization",
                                                "/api/v1/usage")
                                        .hasRole("TENANT")
                                        .requestMatchers(HttpMethod.DELETE, "/api/v1/keys/{keyId}")
                                        .hasRole("TENANT")
                                        .anyRequest()
                                        .denyAll())
                .addFilterBefore(authenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(new RequestBodyLimitFilter(errorWriter), AuthorizationFilter.class);

        return http.build();
    }

    @Bean
    UserDetailsService userDetailsService() {

        return username -> {
            throw new UsernameNotFoundException("Password authentication is disabled");
        };
    }
}
