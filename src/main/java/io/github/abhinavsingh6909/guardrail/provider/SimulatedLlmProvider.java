
package io.github.abhinavsingh6909.guardrail.provider;

import org.springframework.stereotype.Component;

@Component
public class SimulatedLlmProvider implements LlmProvider {

    @Override
    public String generate(String prompt) {
        return "Simulated response for: " + prompt;
    }

    @Override
    public String name() {
        return "simulated";
    }
}
