
package io.github.abhinavsingh6909.guardrail.billing;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.abhinavsingh6909.guardrail.billing.BillingDtos.MonthlyUsage;
import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;

@RestController
@RequestMapping("/api/v1")
public class BillingController {

    private final BillingService billingService;

    public BillingController(
            BillingService billingService) {

        this.billingService = billingService;
    }

    @GetMapping("/usage")
    public MonthlyUsage usage(

            @AuthenticationPrincipal
            TenantPrincipal principal) {

        return billingService.getMonthlyUsage(
            principal.organizationId()
        );
    }
}
