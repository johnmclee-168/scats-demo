variable "image_tags" {
  type = object({ simulator = string, status_processor = string, bridge = string })
}

data "aws_caller_identity" "current" {}

data "aws_ssm_parameter" "p" {
  for_each = toset(["network/vpc_id", "network/public_subnets", "apps/db_clients_sg", "stream/arn", "lake/bucket", "glue/registry"])
  name     = "/${local.name_prefix}/${each.key}"
}

locals {
  p = { for k, v in data.aws_ssm_parameter.p : k => v.value }
}

module "gateway" {
  source           = "../../../modules/gateway"
  name_prefix      = local.name_prefix
  vpc_id           = local.p["network/vpc_id"]
  subnet_id        = split(",", local.p["network/public_subnets"])[0]
  db_clients_sg_id = local.p["apps/db_clients_sg"]
  registry         = "${data.aws_caller_identity.current.account_id}.dkr.ecr.${var.region}.amazonaws.com"
  tags             = var.image_tags
  stream_arn       = local.p["stream/arn"]
  lake_bucket      = local.p["lake/bucket"]
  registry_name    = local.p["glue/registry"]
}

output "instance_id" {
  value = module.gateway.instance_id
}
