output "resource_group" {
  value = azurerm_resource_group.this.name
}

output "aks_name" {
  value = azurerm_kubernetes_cluster.this.name
}

output "get_credentials" {
  description = "Command to point kubectl at the cluster."
  value       = "az aks get-credentials -g ${azurerm_resource_group.this.name} -n ${azurerm_kubernetes_cluster.this.name}"
}

output "acr_login_server" {
  description = "Helm: --set image.registry=<this>"
  value       = azurerm_container_registry.this.login_server
}

output "postgres_jdbc_url" {
  description = "Helm: --set config.postgresUrl=<this>"
  value       = "jdbc:postgresql://${azurerm_postgresql_flexible_server.this.fqdn}:5432/auditflow?sslmode=require"
}

output "key_vault_name" {
  value = azurerm_key_vault.this.name
}

output "key_vault_csi_client_id" {
  description = "Client id for the SecretProviderClass (userAssignedIdentityID)."
  value       = azurerm_kubernetes_cluster.this.key_vault_secrets_provider[0].secret_identity[0].client_id
}
