variable "name_prefix" {
  type = string
}

variable "lake_bucket" {
  type = string
}

variable "lake_bucket_arn" {
  type = string
}

variable "database" {
  description = "Glue database for curated Iceberg tables."
  type        = string
  default     = "scats_demo_curated"
}

variable "schema_dir" {
  description = "Directory with the Avro .avsc files (single source of truth)."
  type        = string
}

variable "script_version" {
  description = "Folder of the active job bundle under glue/ (deploys upload to glue/<sha>/ and glue/current/)."
  type        = string
  default     = "current"
}

variable "workers" {
  type    = number
  default = 2
  validation {
    condition     = var.workers >= 2 && var.workers <= 3
    error_message = "workers is kept at 2-3 G.1X for cost."
  }
}
