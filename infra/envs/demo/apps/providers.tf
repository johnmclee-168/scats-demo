# Provider pinned to Sydney with the project's default tags; any other Region fails validation.
terraform {
  required_version = ">= 1.10"
  required_providers {
    aws    = { source = "hashicorp/aws", version = "~> 6.0" }
    random = { source = "hashicorp/random", version = "~> 3.6" }
  }
}

variable "region" {
  type    = string
  default = "ap-southeast-2"
  validation {
    condition     = var.region == "ap-southeast-2"
    error_message = "John Lee SCATS Demo runs only in ap-southeast-2 (Sydney); see CLAUDE.md."
  }
}

variable "owner" {
  description = "Owner tag value (from terraform.tfvars, not committed)."
  type        = string
  default     = "unset"
}

locals {
  env         = "demo"
  name_prefix = "scats-demo-${local.env}"
}

provider "aws" {
  region = var.region
  default_tags {
    tags = { project = "scats-demo", env = local.env, owner = var.owner, managed-by = "terraform" }
  }
}
