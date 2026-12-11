data "aws_ssm_parameter" "lake_bucket" {
  name = "/${local.name_prefix}/lake/bucket"
}

module "athena" {
  source      = "../../../modules/athena"
  name_prefix = local.name_prefix
  lake_bucket = data.aws_ssm_parameter.lake_bucket.value
  query_dir   = "${path.root}/../../../../insights-api/src/main/resources/athena"
}

output "workgroup" {
  value = module.athena.workgroup
}
