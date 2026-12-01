package com.auditflow.api.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Authentication (ADR 0015). Off by default so local development and the Testcontainers tests need
 * no identity provider; on in Kubernetes with Keycloak.
 *
 * @param enabled require a JWT bearer token on /api and /mcp
 * @param tenantClaim JWT claim that carries the tenant id
 * @param rolesClaim dotted path to the roles array (Keycloak: realm_access.roles)
 */
@Validated
@ConfigurationProperties("auditflow.security")
public record AuthProperties(
        boolean enabled,
        @NotBlank String tenantClaim,
        @NotBlank String rolesClaim) {

    public AuthProperties {
        tenantClaim = tenantClaim == null || tenantClaim.isBlank() ? "tenant_id" : tenantClaim;
        rolesClaim = rolesClaim == null || rolesClaim.isBlank() ? "realm_access.roles" : rolesClaim;
    }
}
