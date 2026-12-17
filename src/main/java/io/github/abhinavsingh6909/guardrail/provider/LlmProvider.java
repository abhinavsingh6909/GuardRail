package io.github.abhinavsingh6909.guardrail.provider;

public interface LlmProvider {
    // An upper bound on successful output UTF-8 bytes, without a provider call.
    int maxOutputBytes(String prompt);

    String generate(String prompt);

    String name();
}
