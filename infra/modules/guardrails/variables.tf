variable "alert_emails" {
  description = "Who receives budget alerts (set in terraform.tfvars, never committed)."
  type        = list(string)
  sensitive   = true
  validation {
    condition     = length(var.alert_emails) > 0
    error_message = "at least one alert email is required"
  }
}

variable "project_limit_usd" {
  description = "Total AWS spend cap for the whole project (CLAUDE.md: USD $100)."
  type        = number
  default     = 100
}

variable "daily_limit_usd" {
  description = "Daily alert threshold while the demo environment is up."
  type        = number
  default     = 5
}
