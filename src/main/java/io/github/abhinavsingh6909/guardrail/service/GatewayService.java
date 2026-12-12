
package io.github.abhinavsingh6909.guardrail.service;

import org.springframework.stereotype.Service;

import io.github.abhinavsingh6909.guardrail.dto.ChatRequest;
import io.github.abhinavsingh6909.guardrail.dto.ChatResponse;
import io.github.abhinavsingh6909.guardrail.provider.LlmProvider;

@Service
public class GatewayService {

    private final LlmProvider provider;

    public GatewayService(LlmProvider provider) {
        this.provider = provider;
    }

    public ChatResponse chat(ChatRequest request) {

        String response = provider.generate(request.prompt());

        return new ChatResponse(provider.name(), response);
    }
}
