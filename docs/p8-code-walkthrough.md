# P8 code walkthrough: security, Helm, kind, Terraform and releases

Phase 8 takes AuditFlow from "runs on my Mac mini" to "installs on any Kubernetes":
- a JWT resource server with roles, with the tenant taken from the token
- one Helm chart with a local kind setup
- Terraform for AKS and EKS
- a tag-driven release pipeline

## 1. The big picture

```
git tag v1.0.0 ──▶ release.yml ──▶ verify ──▶ 3 images (GHCR, SBOM + provenance) ──▶ chart (OCI) ──▶ GitHub release

terraform apply (azure | aws) ──▶ cluster + registry + PostgreSQL(pgvector) + secrets store
        └─ outputs ─▶ helm upgrade --install auditflow oci://ghcr.io/<owner>/charts/auditflow --set ...

Request ─▶ Ingress ─▶ api-service
             SecurityFilterChain: JWT? ─▶ roles from realm_access.roles ─▶ URL rules
             @CurrentTenant ─▶ tenant_id claim (header ignored) ─▶ use case
```

## 2. Security (api-service)

| Class | Role |
|---|---|
| `config/AuthProperties` | `auditflow.security.enabled`, `tenant-claim`, `roles-claim` |
| `config/SecurityConfig` | One `SecurityFilterChain`: permit-all when disabled; stateless JWT + URL rules when enabled; `roles()` converter for nested claims |
| `adapter/in/web/tenant/CurrentTenant` | Parameter annotation |
| `adapter/in/web/tenant/TenantArgumentResolver` | `HandlerMethodArgumentResolver` + `WebMvcConfigurer`: JWT claim, else header/default; 403 / 400 cases |
| `deploy/keycloak/auditflow-realm.json` | Realm, roles, `tenant_id` mapper, `auditflow-web` (PKCE) and `auditflow-cli` clients, demo users |

URL rules (evaluated top to bottom):

| Path | Who |
|---|---|
| `/actuator/health/**`, `/actuator/info`, `/v3/api-docs/**`, `/swagger-ui/**` | everyone |
| `POST /api/v1/evals/run` | ADMIN |
| `/api/v1/evals/**`, `/api/v1/audit/**`, `/mcp` | AUDITOR, ADMIN |
| `/api/**` | USER, AUDITOR, ADMIN |
| anything else | nobody |

Try it locally:
```bash
docker compose -f deploy/docker-compose.yml --profile auth up -d keycloak
export SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI=http://localhost:8180/realms/auditflow
AUDITFLOW_SECURITY_ENABLED=true ./mvnw -pl api-service spring-boot:run
TOKEN=$(curl -s -d grant_type=password -d client_id=auditflow-cli -d username=marco -d password=marco \
  http://localhost:8180/realms/auditflow/protocol/openid-connect/token | jq -r .access_token)
curl -H "Authorization: Bearer $TOKEN" localhost:8080/api/v1/audit
```

## 3. Helm chart (`deploy/helm/auditflow`)

| Template | What it adds |
|---|---|
| `_helpers.tpl` | Names, labels, image `registry/auditflow-<component>:<tag>`, shared Spring env (secrets by `secretKeyRef`, OTLP on/off), probes |
| `configmap.yaml` / `secret.yaml` | Non-secret env; secret only when `secrets.existingSecret` is empty; `required` issuer when security is on |
| `api-service-deployment.yaml`, `ingest-worker-deployment.yaml` | Rolling update `maxUnavailable: 0`, config checksum, startup/liveness/readiness, `preStop` sleep, non-root, shared uploads volume |
| `web-deployment.yaml` | nginx SPA; `API_URL` points at the api Service for port-forward use |
| `services.yaml`, `ingress.yaml` | `/api` and `/mcp` → api-service, `/` → web; `proxy-buffering: off` for SSE |
| `*-hpa.yaml`, `pdb.yaml` | CPU autoscaling, at least one API pod during node drains |
| `networkpolicy.yaml` | Optional: only web + ingress controller reach the API; the worker accepts nothing inbound |
| `pvc.yaml` | Uploads volume (`helm.sh/resource-policy: keep`) |
| `tests/test-health.yaml` | `helm test`: both readiness endpoints |

Local Kubernetes: `scripts/kind-up.sh` creates the cluster, installs ingress-nginx, builds and loads the images, applies `deploy/kind/infra.yaml`, installs the chart with `values-kind.yaml`, and runs `helm test`. The UI is then on http://localhost:8088.

## 4. Terraform (`infra/terraform`)

- **Azure:**
  - AKS: Azure CNI overlay + Cilium network policy, OIDC + workload identity, autoscaling system pool, Container Insights, Key Vault CSI add-on.
  - ACR, with `AcrPull` granted to the kubelet identity.
  - PostgreSQL Flexible Server 16 with `azure.extensions=VECTOR` (otherwise Flyway's `CREATE EXTENSION vector` fails).
  - Key Vault holding the generated password, readable by the CSI identity.
- **AWS:**
  - `terraform-aws-modules/vpc` (3 AZs, single NAT for cost) and `terraform-aws-modules/eks` (managed node group, IRSA, EBS CSI and pod-identity add-ons).
  - Immutable ECR repositories with scan on push.
  - RDS PostgreSQL 17 with `manage_master_user_password`, so the password lives in Secrets Manager and Terraform never sees it.
- Both stacks default to EU regions (Italy North, Milan) for data residency. Outputs give `kubectl` credentials, the registry, and the JDBC URL for `helm --set`.

## 5. CI/CD

| Workflow | When | What |
|---|---|---|
| `ci.yml` → `helm` | every PR | `helm lint --strict` (default + kind), `helm template` × 3 value sets → `kubeconform -strict` (k8s 1.33), infra manifests too |
| `ci.yml` → `terraform` | every PR | matrix azure/aws: `fmt -check`, `init -backend=false`, `validate` |
| `deploy-kind.yml` | manual / label `run-kind` | Build images, kind cluster, infra, `helm install --wait`, `helm test`, diagnostics on failure |
| `release.yml` | tag `v*.*.*` | Version from tag, verify, images with SBOM + provenance + attestation, chart to `oci://ghcr.io/<owner>/charts`, GitHub release |

## 6. Interview Q&A

**Q1. How do you stop a user from reading another tenant's data?**
The tenant never comes from the request when there is a token. A `HandlerMethodArgumentResolver` reads the `tenant_id` claim from the validated JWT and ignores `X-Tenant-Id`; a token without the claim gets 403. Every use case takes the tenant as its first argument, and every Mongo, pgvector and Redis query filters by it. Controllers can't get it wrong because they never parse it.

**Q2. Why keep security switchable?**
So local development and Testcontainers ITs don't need Keycloak. The flag selects between two filter chains in one class; the secured chain is covered by `SecurityRulesTest` using Spring Security's `jwt()` request post-processor. In Helm, turning it on without an issuer URI fails the render (`required`), so it can't be half-enabled.

**Q3. Walk me through your Kubernetes deployment for a Spring Boot service.**
- **Probes:** a startup probe on the liveness group gives the JVM up to 3 minutes; liveness and readiness use Boot's health groups.
- **Rollouts:** `maxUnavailable: 0`, plus a `preStop` sleep so the endpoints controller removes the pod before Spring's graceful shutdown starts. A config checksum annotation restarts pods when the ConfigMap changes.
- **Pod security:** non-root with a numeric uid (so `runAsNonRoot` can verify it), seccomp `RuntimeDefault`, all capabilities dropped.
- **Scaling and availability:** HPA on CPU, plus a PDB.
- **Secrets:** from an external store via `existingSecret`.

**Q4. Why is Kafka/Mongo/Redis not managed in your Terraform?**
Cost and scope for a demo. Managed Postgres was worth it because pgvector and backups matter most. The chart only takes endpoints, so moving to MSK/Event Hubs, DocumentDB/Cosmos or Managed Redis is a values change plus SASL/TLS config. ADR 0016 records that path.

**Q5. How is a release built and how do you trust the image?**
A semver tag triggers the pipeline:
1. The Maven version is set from the tag and the full verify runs.
2. Each image is built with Buildx and pushed with an SBOM and max-mode provenance, and `attest-build-provenance` signs an attestation in GitHub's store, so `gh attestation verify` can prove which workflow built it.
3. The chart is versioned the same way and pushed to GHCR as an OCI artifact, so one tag gives images and chart that match.

**Q6. How do you validate infra code without applying it?**
- Helm: `lint --strict`, then render with several value sets and validate every manifest against the Kubernetes 1.33 schema with kubeconform.
- Terraform: `fmt -check` plus `validate`, with no backend and no credentials.
- An end-to-end kind install with `helm test` runs on demand, because it takes about 15 minutes.
