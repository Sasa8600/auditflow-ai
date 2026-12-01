terraform {
  required_version = ">= 1.9"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.95"
    }
  }

  # State in S3 with native locking (create the bucket once, then: terraform init -backend-config=backend.hcl).
  backend "s3" {}
}

provider "aws" {
  region = var.region

  default_tags {
    tags = {
      project     = "auditflow"
      environment = var.environment
      managed-by  = "terraform"
    }
  }
}
