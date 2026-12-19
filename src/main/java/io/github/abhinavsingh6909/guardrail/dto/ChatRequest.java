package io.github.abhinavsingh6909.guardrail.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChatRequest(
        @NotBlank(message = "Prompt cannot be blank")
                @Size(max = 4000, message = "Prompt is too long")
                String prompt) {}
