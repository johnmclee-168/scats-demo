variable "name_prefix" {
  type = string
}

variable "lake_bucket" {
  type = string
}

variable "database" {
  type    = string
  default = "scats_demo_curated"
}

variable "bytes_scanned_cutoff" {
  description = "Per-query scan limit in bytes (cost guard)."
  type        = number
  default     = 104857600 # 100 MB
  validation {
    condition     = var.bytes_scanned_cutoff >= 10485760 && var.bytes_scanned_cutoff <= 1073741824
    error_message = "cutoff must be between 10 MB (Athena minimum) and 1 GB."
  }
}

variable "query_dir" {
  description = "Directory with the Athena template SQL (insights-api resources)."
  type        = string
}
