
package io.github.abhinavsingh6909.guardrail.provider;

public interface LlmProvider {

    String generate(String prompt);

    String name();
}
