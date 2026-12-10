variable "name_prefix" {
  description = "Resource name prefix, for example scats-demo-demo."
  type        = string
  validation {
    condition     = can(regex("^scats-demo-[a-z0-9-]+$", var.name_prefix))
    error_message = "name_prefix must start with scats-demo-."
  }
}

variable "expire_days" {
  description = "Days before raw/, landing/, quarantine/ and athena-results/ objects expire (cost control)."
  type        = number
  default     = 7
  validation {
    condition     = var.expire_days >= 1 && var.expire_days <= 30
    error_message = "expire_days must be between 1 and 30."
  }
}

variable "force_destroy" {
  description = "Allow demo-down to delete the bucket with its objects."
  type        = bool
  default     = true
}
