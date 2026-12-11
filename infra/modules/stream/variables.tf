variable "name_prefix" {
  type = string
}

variable "lake_bucket_arn" {
  description = "ARN of the lake bucket Firehose writes raw/ into."
  type        = string
}

variable "shard_count" {
  description = "Provisioned shards (1 shard = 1 MB/s or 1,000 records/s in; the demo needs about 40 records/s)."
  type        = number
  default     = 1
  validation {
    condition     = var.shard_count >= 1 && var.shard_count <= 2
    error_message = "shard_count is capped at 2 for cost (USD $100 project limit)."
  }
}

variable "buffer_seconds" {
  type    = number
  default = 60
}
