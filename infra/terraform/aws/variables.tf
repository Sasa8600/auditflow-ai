variable "name" {
  description = "Prefix for every resource name."
  type        = string
  default     = "auditflow"
}

variable "environment" {
  type    = string
  default = "dev"
}

variable "region" {
  description = "AWS region. eu-south-1 (Milan) keeps invoice data in Italy."
  type        = string
  default     = "eu-south-1"
}

variable "kubernetes_version" {
  type    = string
  default = "1.33"
}

variable "node_instance_types" {
  type    = list(string)
  default = ["m6i.xlarge"]
}

variable "vpc_cidr" {
  type    = string
  default = "10.40.0.0/16"
}

variable "postgres_instance_class" {
  type    = string
  default = "db.t4g.small"
}
