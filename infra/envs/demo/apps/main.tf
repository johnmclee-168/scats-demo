# API runtime. Image tags (git SHAs) are passed by demo-up / the deploy workflows.
variable "image_tags" {
  type = object({ site_api = string, insights_api = string, arcgis_stub = string })
}

data "aws_ssm_parameter" "p" {
  for_each = toset(["network/vpc_id", "network/public_subnets", "network/private_subnets", "lake/bucket", "auth/issuer", "athena/workgroup", "glue/database"])
  name     = "/${local.name_prefix}/${each.key}"
}

data "aws_ecr_repository" "images" {
  for_each = toset(["site-api", "insights-api", "arcgis-stub"])
  name     = "scats-demo/${each.key}"
}

locals {
  p = { for k, v in data.aws_ssm_parameter.p : k => v.value }
}

module "apps" {
  source             = "../../../modules/apps"
  name_prefix        = local.name_prefix
  vpc_id             = local.p["network/vpc_id"]
  public_subnet_ids  = split(",", local.p["network/public_subnets"])
  private_subnet_ids = split(",", local.p["network/private_subnets"])
  images = {
    site_api     = "${data.aws_ecr_repository.images["site-api"].repository_url}:${var.image_tags.site_api}"
    insights_api = "${data.aws_ecr_repository.images["insights-api"].repository_url}:${var.image_tags.insights_api}"
    arcgis_stub  = "${data.aws_ecr_repository.images["arcgis-stub"].repository_url}:${var.image_tags.arcgis_stub}"
  }
  oidc = {
    issuer       = local.p["auth/issuer"]
    jwk_set_uri  = "${local.p["auth/issuer"]}/.well-known/jwks.json"
    scope_prefix = "scats-demo/"
  }
  lake_bucket      = local.p["lake/bucket"]
  athena_workgroup = local.p["athena/workgroup"]
  glue_database    = local.p["glue/database"]
}

output "alb_dns_name" {
  value = module.apps.alb_dns_name
}
