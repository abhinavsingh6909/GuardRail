package io.github.abhinavsingh6909.guardrail.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.abhinavsingh6909.guardrail.filter.ChatMetricsFilter;
import io.github.abhinavsingh6909.guardrail.observability.ChatMetrics;

@RestController
public class MetricsController {
    private final ChatMetricsFilter metrics;

    public MetricsController(ChatMetricsFilter metrics) {
        this.metrics = metrics;
    }

    @GetMapping("/api/v1/admin/metrics")
    public ChatMetrics.Snapshot metrics() {
        return metrics.snapshot();
    }
}
