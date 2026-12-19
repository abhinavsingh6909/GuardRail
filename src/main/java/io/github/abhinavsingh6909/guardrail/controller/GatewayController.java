
package io.github.abhinavsingh6909.guardrail.controller;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.abhinavsingh6909.guardrail.dto.ChatRequest;
import io.github.abhinavsingh6909.guardrail.dto.ChatResponse;
import io.github.abhinavsingh6909.guardrail.filter.ChatMetricsFilter;
import io.github.abhinavsingh6909.guardrail.filter.RequestIdFilter;
import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;
import io.github.abhinavsingh6909.guardrail.service.GatewayService;

@RestController
@RequestMapping("/api/v1")
public class GatewayController {

    private final GatewayService gatewayService;

    public GatewayController(
            GatewayService gatewayService) {

        this.gatewayService = gatewayService;
    }

    @PostMapping("/chat")
    public ChatResponse chat(

            @AuthenticationPrincipal
            TenantPrincipal principal,

            @RequestAttribute(RequestIdFilter.REQUEST_ID)
            String requestId,

            @Valid @RequestBody
            ChatRequest request,

            HttpServletRequest servletRequest) {

        ChatResponse result = gatewayService.chat(
            principal,
            UUID.fromString(requestId),
            request
        );
        servletRequest.setAttribute(ChatMetricsFilter.OBSERVATION,
            ChatMetricsFilter.observation(result));
        return result;
    }
}
