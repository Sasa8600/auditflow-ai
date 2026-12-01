output "cluster_name" {
  value = module.eks.cluster_name
}

output "get_credentials" {
  description = "Command to point kubectl at the cluster."
  value       = "aws eks update-kubeconfig --region ${var.region} --name ${module.eks.cluster_name}"
}

output "ecr_registry" {
  description = "Helm: --set image.registry=<this>"
  value       = split("/", aws_ecr_repository.this["api-service"].repository_url)[0]
}

output "postgres_jdbc_url" {
  description = "Helm: --set config.postgresUrl=<this>"
  value       = "jdbc:postgresql://${aws_db_instance.postgres.endpoint}/auditflow?sslmode=require"
}

output "postgres_secret_arn" {
  description = "Secrets Manager secret with the generated master password."
  value       = aws_db_instance.postgres.master_user_secret[0].secret_arn
}
