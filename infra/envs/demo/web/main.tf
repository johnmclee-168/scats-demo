data "aws_ssm_parameter" "p" {
  for_each = toset(["apps/alb_dns", "auth/user_pool_id"])
  name     = "/${local.name_prefix}/${each.key}"
}

data "aws_ssm_parameter" "origin_secret" {
  name            = "/${local.name_prefix}/apps/origin-secret"
  with_decryption = true
}

module "web" {
  source        = "../../../modules/web"
  name_prefix   = local.name_prefix
  alb_dns_name  = data.aws_ssm_parameter.p["apps/alb_dns"].value
  origin_secret = data.aws_ssm_parameter.origin_secret.value
  user_pool_id  = data.aws_ssm_parameter.p["auth/user_pool_id"].value
  scopes        = ["scats-demo/sites:read", "scats-demo/insights:read", "scats-demo/notes:write"]
}

output "url" {
  value = module.web.url
}
