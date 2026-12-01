# 0016. One Helm chart, kind for local Kubernetes, Terraform for AKS and EKS

- **Status:** Accepted
- **Date:** 2026-12-01

## Context
P8 makes AuditFlow deployable beyond Docker Compose. The target audience is EU employers using Azure or AWS. Cost has to stay low (a demo, not a product), and the same artifacts should run on a laptop.

## Decision
- **One chart `deploy/helm/auditflow`** for api-service, ingest-worker and web, not an umbrella of sub-charts. The three share config, secrets and the upload volume, so one chart keeps values in one place.
  - Probes: startup, liveness and readiness on the Boot health groups.
  - Pods: `preStop` sleep for a clean drain, non-root (numeric uid 1000), seccomp `RuntimeDefault`, all capabilities dropped.
  - Rollouts: a config checksum annotation restarts pods when config changes.
  - Scaling and access: HPA and PDB for the API; a same-origin Ingress (`/api`, `/mcp`, `/`) with buffering off for SSE; optional NetworkPolicies; `helm test` checks readiness.
  - Secrets: from the chart for demos, or `secrets.existingSecret` (Key Vault CSI / External Secrets) for real clusters.
- **Infra is not in the chart.** Kafka, MongoDB, Postgres and Redis are endpoints in `values`:
  - kind: `deploy/kind/infra.yaml` (single replica, same images as compose).
  - Cloud: managed PostgreSQL with pgvector from Terraform. Kafka, MongoDB and Redis Stack run in-cluster for the demo; MSK/Event Hubs, DocumentDB/Cosmos and Managed Redis are the production path.
- **Uploads:** one shared PVC between api and worker. It is RWO on kind (single node) and RWX (Azure Files / EFS) in the cloud. An object-storage adapter (Blob/S3) behind the existing port would remove it.
- **Terraform:** two equivalent stacks, `infra/terraform/azure` (AKS, ACR, Flexible Server, Key Vault, Log Analytics) and `infra/terraform/aws` (VPC, EKS via terraform-aws-modules, ECR, RDS).
  - EU regions by default.
  - Remote state via `-backend-config`.
  - CI runs `fmt -check` and `validate` only; there is no `apply` from CI.
- **Release:** a `vX.Y.Z` tag builds the version, pushes three images to GHCR with SBOM and provenance attestations, pushes the chart as an OCI artifact, and creates a GitHub release.
- **Gates:** every PR runs `helm lint --strict` and `kubeconform` on the rendered chart (demo, kind, and secured + NetworkPolicy values). A full kind install + `helm test` is a labelled/manual workflow.

## Consequences
- ➕ The same chart runs on kind, AKS and EKS; only values change. Terraform outputs map directly onto `--set` flags.
- ➕ Cheap demo footprint: a single node pool, one burstable Postgres, no managed Kafka bill.
- ➖ In-cluster stateful services need backups and upgrades by hand. That is acceptable for a demo; the ADR names the managed replacements.
- ➖ Ollama in the cluster needs GPUs, so cloud installs use the `provider` profile (hosted model) and kind uses the host's Ollama.

## Alternatives considered
- **Bitnami sub-charts for infra:** convenient, but their image licensing changed in 2025, and they add a lot of values surface. Plain manifests are enough for kind.
- **Kustomize:** fine for overlays, but Helm gives packaging, versioning, OCI distribution and `helm test`, which the release flow uses.
- **Pulumi / Bicep / CDK:** Terraform covers both clouds with one language, and it is what EU job ads ask for most.
