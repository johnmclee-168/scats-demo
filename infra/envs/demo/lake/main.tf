module "lake" {
  source      = "../../../modules/lake"
  name_prefix = local.name_prefix
}

output "bucket" {
  value = module.lake.bucket
}
