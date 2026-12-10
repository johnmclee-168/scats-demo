variable "script_version" {
  description = "Folder of the active Glue bundle under glue/."
  type        = string
  default     = "current"
}

data "aws_ssm_parameter" "lake_bucket" {
  name = "/${local.name_prefix}/lake/bucket"
}

module "glue" {
  source          = "../../../modules/glue"
  name_prefix     = local.name_prefix
  lake_bucket     = data.aws_ssm_parameter.lake_bucket.value
  lake_bucket_arn = "arn:aws:s3:::${data.aws_ssm_parameter.lake_bucket.value}"
  schema_dir      = "${path.root}/../../../../schemas/avro"
  script_version  = var.script_version
}

output "job_name" {
  value = module.glue.job_name
}
