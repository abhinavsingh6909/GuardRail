package io.github.abhinavsingh6909.guardrail.provider;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "guardrail.resilience.enabled", havingValue = "true")
public class ProviderResilienceConfiguration {
    @Bean(destroyMethod = "close")
    @Primary
    ResilientLlmProvider resilientLlmProvider(
            SimulatedLlmProvider primary,
            @Value("${guardrail.resilience.fallback-mode:SUCCESS}") SimulationMode fallbackMode,
            @Value("${guardrail.resilience.fallback-delay-ms:0}") long fallbackDelayMillis,
            @Value("${guardrail.resilience.attempt-timeout-ms:1000}") long timeoutMillis,
            @Value("${guardrail.resilience.failure-threshold:3}") int threshold,
            @Value("${guardrail.resilience.cooldown-ms:30000}") long cooldownMillis,
            @Value("${guardrail.resilience.workers:8}") int workers) {
        return new ResilientLlmProvider(
                primary,
                new SimulatedLlmProvider(fallbackMode, fallbackDelayMillis),
                timeoutMillis,
                threshold,
                cooldownMillis,
                workers);
    }
}
