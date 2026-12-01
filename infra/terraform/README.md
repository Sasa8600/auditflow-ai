# Infrastructure (Terraform)

Two equivalent stacks; pick the cloud. Both create a Kubernetes cluster, a container registry and a managed PostgreSQL with pgvector. Kafka, MongoDB and Redis Stack run in the cluster for the demo ([ADR 0016](../../docs/adr/0016-helm-chart-and-terraform-for-aks-and-eks.md)).

| | Azure (`azure/`) | AWS (`aws/`) |
|---|---|---|
| Cluster | AKS, Azure CNI overlay + Cilium, workload identity, autoscaling pool | EKS (terraform-aws-modules), managed node group, IRSA, EBS CSI |
| Registry | ACR (AcrPull for the kubelet) | ECR (immutable tags, scan on push) |
| PostgreSQL | Flexible Server 16, `azure.extensions=VECTOR` | RDS 17, password in Secrets Manager |
| Secrets | Key Vault + Secrets Store CSI add-on | Secrets Manager |
| Logs | Log Analytics (Container Insights) | CloudWatch (add-on optional) |
| Region default | `italynorth` | `eu-south-1` (Milan) |

```bash
cd infra/terraform/azure            # or aws
cp backend.hcl.example backend.hcl  # remote state, created once
terraform init -backend-config=backend.hcl
terraform plan -var-file=terraform.tfvars -out plan.tfplan
terraform apply plan.tfplan
$(terraform output -raw get_credentials)

helm upgrade --install auditflow ../../../deploy/helm/auditflow -n auditflow --create-namespace \
  --set image.registry=$(terraform output -raw acr_login_server) \
  --set config.postgresUrl="$(terraform output -raw postgres_jdbc_url)" \
  --set secrets.existingSecret=auditflow-secrets
```

CI runs `terraform fmt -check` and `terraform validate` for both stacks on every PR; nothing is applied from CI.
