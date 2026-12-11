# Reads the lake bucket from SSM (written by the lake component), never from another state file.
data "aws_ssm_parameter" "lake_bucket" {
  name = "/${local.name_prefix}/lake/bucket"
}

module "stream" {
  source          = "../../../modules/stream"
  name_prefix     = local.name_prefix
  lake_bucket_arn = "arn:aws:s3:::${data.aws_ssm_parameter.lake_bucket.value}"
}

output "stream_arn" {
  value = module.stream.stream_arn
}
