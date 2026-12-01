variable "name" {
  description = "Prefix for every resource name (lowercase letters and digits)."
  type        = string
  default     = "auditflow"

  validation {
    condition     = can(regex("^[a-z][a-z0-9]{2,15}$", var.name))
    error_message = "Use 3-16 lowercase letters or digits, starting with a letter."
  }
}

variable "environment" {
  description = "Environment suffix, e.g. dev or prod."
  type        = string
  default     = "dev"
}

variable "location" {
  description = "Azure region. West Europe or Italy North keep invoice data in the EU."
  type        = string
  default     = "italynorth"
}

variable "kubernetes_version" {
  description = "AKS version; null = the region default."
  type        = string
  default     = null
}

variable "node_vm_size" {
  description = "VM size of the AKS node pool. 4 vCPU / 16 GB fits the services plus in-cluster Kafka, MongoDB and Redis."
  type        = string
  default     = "Standard_D4s_v5"
}

variable "node_min_count" {
  type    = number
  default = 1
}

variable "node_max_count" {
  type    = number
  default = 3
}

variable "postgres_sku" {
  description = "Flexible Server SKU. Burstable is enough for the demo."
  type        = string
  default     = "B_Standard_B2s"
}

variable "tags" {
  type    = map(string)
  default = {}
}
