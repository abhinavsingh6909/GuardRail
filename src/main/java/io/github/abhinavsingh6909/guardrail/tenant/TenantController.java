
package io.github.abhinavsingh6909.guardrail.tenant;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.abhinavsingh6909.guardrail.security.TenantPrincipal;

import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OnboardRequest;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.CreateKeyRequest;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.KeyIssued;
import io.github.abhinavsingh6909.guardrail.tenant.TenantDtos.OrganizationResponse;

@RestController
@RequestMapping("/api/v1")
public class TenantController {

    private final TenantService tenantService;

    public TenantController(
            TenantService tenantService) {

        this.tenantService = tenantService;
    }

    @PostMapping("/admin/organizations")
    public ResponseEntity<KeyIssued> onboard(
            @Valid @RequestBody OnboardRequest request) {

        KeyIssued issuedKey =
            tenantService.onboard(request);

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .cacheControl(CacheControl.noStore())
            .body(issuedKey);
    }

    @GetMapping("/organization")
    public OrganizationResponse organization(

            @AuthenticationPrincipal
            TenantPrincipal principal) {

        return tenantService.getOrganization(
            principal.organizationId()
        );
    }

    @PostMapping("/keys")
    public ResponseEntity<KeyIssued> createKey(

            @AuthenticationPrincipal
            TenantPrincipal principal,

            @Valid @RequestBody
            CreateKeyRequest request) {

        KeyIssued issuedKey =
            tenantService.createKey(
                principal.organizationId(),
                request.label()
            );

        return ResponseEntity
            .status(HttpStatus.CREATED)
            .cacheControl(CacheControl.noStore())
            .body(issuedKey);
    }

    @DeleteMapping("/keys/{keyId}")
    public ResponseEntity<Void> revokeKey(

            @AuthenticationPrincipal
            TenantPrincipal principal,

            @PathVariable("keyId")
            UUID keyId) {

        tenantService.revokeKey(
            principal.organizationId(),
            keyId
        );

        return ResponseEntity.noContent().build();
    }
}
