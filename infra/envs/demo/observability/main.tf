variable "alert_emails" {
  type      = list(string)
  sensitive = true
}

data "aws_ssm_parameter" "p" {
  for_each = toset(["apps/alb_arn_suffix", "apps/db_identifier", "stream/name", "stream/firehose", "glue/job_name", "athena/workgroup"])
  name     = "/${local.name_prefix}/${each.key}"
}

locals {
  p = { for k, v in data.aws_ssm_parameter.p : k => v.value }
}

module "observability" {
  source                    = "../../../modules/observability"
  name_prefix               = local.name_prefix
  alert_emails              = var.alert_emails
  alb_arn_suffix            = local.p["apps/alb_arn_suffix"]
  target_group_arn_suffixes = {}
  stream_name               = local.p["stream/name"]
  firehose_name             = local.p["stream/firehose"]
  glue_job_name             = local.p["glue/job_name"]
  athena_workgroup          = local.p["athena/workgroup"]
  db_identifier             = local.p["apps/db_identifier"]
}
