variable "name_prefix" {
  type = string
}

variable "vpc_id" {
  type = string
}

variable "public_subnet_ids" {
  type = list(string)
}

variable "private_subnet_ids" {
  type = list(string)
}

variable "images" {
  description = "Full image references (repository:git-sha) for site-api, insights-api and arcgis-stub."
  type        = object({ site_api = string, insights_api = string, arcgis_stub = string })
}

variable "oidc" {
  description = "Issuer, JWK set URI and scope prefix of the identity provider (Cognito)."
  type        = object({ issuer = string, jwk_set_uri = string, scope_prefix = string })
}

variable "lake_bucket" {
  type = string
}

variable "athena_workgroup" {
  type = string
}

variable "glue_database" {
  type = string
}

variable "db_instance_class" {
  type    = string
  default = "db.t4g.micro"
  validation {
    condition     = contains(["db.t4g.micro", "db.t4g.small"], var.db_instance_class)
    error_message = "only db.t4g.micro or db.t4g.small (cost)."
  }
}

variable "task_size" {
  description = "Fargate CPU units and memory (MiB) per task."
  type        = object({ cpu = number, memory = number })
  default     = { cpu = 256, memory = 512 }
}

variable "desired_count" {
  type    = number
  default = 1
  validation {
    condition     = var.desired_count >= 1 && var.desired_count <= 2
    error_message = "1 task per service (2 only briefly for the HA talking point)."
  }
}
