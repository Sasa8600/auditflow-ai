# 0015. JWT resource server: Keycloak roles, tenant only from the token, off by default

- **Status:** Accepted
- **Date:** 2026-12-01

## Context
Until P7 every endpoint was open, and the tenant came from configuration or an `X-Tenant-Id` header. That is fine on a Mac mini bound to 127.0.0.1, but not in a cluster. ADR 0011 moved OAuth2 to P8. Requirements:
- Three roles. Users work with documents; auditors also read the AI audit trail, eval results and MCP; admins also run evaluations (they cost model time).
- **A tenant must not be selectable by the caller** once there is a token.
- Local development and the Testcontainers ITs must keep working without an identity provider.

## Decision
- **Spring Security OAuth2 resource server** (`spring-boot-starter-oauth2-resource-server`) with stateless JWT and no sessions. CSRF is off because only bearer tokens are used, never cookies.
- **Feature flag:** `auditflow.security.enabled` (env `AUDITFLOW_SECURITY_ENABLED`), default `false`. When it is false, a single permit-all filter chain keeps the previous behaviour. When it is true, `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI` points at the Keycloak realm, and the Helm chart refuses to render without it.
- **Roles** come from `realm_access.roles` (the claim path is configurable) and are mapped to `ROLE_USER/AUDITOR/ADMIN`:
  - `POST /api/v1/evals/run`: ADMIN
  - `/api/v1/evals/**`, `/api/v1/audit/**`, `/mcp`: AUDITOR or ADMIN
  - other `/api/**`: any of the three
  - health, info and OpenAPI: open
  - anything else: denied
- **Tenant:** controllers take `@CurrentTenant String tenantId`, resolved by a `HandlerMethodArgumentResolver`. With a JWT, the tenant comes from the `tenant_id` claim only; the header is ignored, and a token without the claim gets 403. Without a JWT (security off), the header or the default is used, and a header over 64 characters gets 400.
- **Keycloak** realm export in `deploy/keycloak/`, with roles, a `tenant_id` user-attribute mapper, a PKCE client for the UI, a CLI client for curl, and two demo users. The compose profile `auth` starts it.

## Consequences
- ➕ One switch from demo to secured. Controllers no longer know where the tenant comes from, and the rules are in one class and tested with `jwt()` in `SecurityRulesTest`.
- ➕ Tenant isolation is enforced at the edge, so a forged header cannot read another tenant's data.
- ➖ The Angular UI has **no OIDC login yet**, so the kind demo runs with security off. The next step is an `angular-auth-oidc-client` PKCE flow with the `auditflow-web` client that already exists in the realm.
- ➖ MCP calls are role-protected, but still use the configured MCP tenant (`auditflow.mcp.tenant`): the MCP tool callbacks don't see the servlet security context yet.

## Alternatives considered
- **API gateway / oauth2-proxy in front:** keeps Spring unaware of identity, but the tenant would have to be passed as a trusted header. That is the same problem again, one hop further.
- **Method security (`@PreAuthorize`) on use cases:** puts Spring into the application layer, which ArchUnit forbids. URL rules on the adapter edge are enough for this API.
