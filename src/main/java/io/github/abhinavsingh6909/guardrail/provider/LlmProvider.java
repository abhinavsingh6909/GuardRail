package io.github.abhinavsingh6909.guardrail.provider;

import java.util.Optional;

public interface LlmProvider {
    // Providers must opt in with a versioned namespace covering response behavior.
    default Optional<String> cacheNamespace() { return Optional.empty(); }

    // An upper bound on successful output UTF-8 bytes, without a provider call.
    int maxOutputBytes(String prompt);

    String generate(String prompt);

    String name();
}
