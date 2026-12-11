module "auth" {
  source      = "../../../modules/auth"
  name_prefix = local.name_prefix
}

output "issuer" {
  value = module.auth.issuer
}
