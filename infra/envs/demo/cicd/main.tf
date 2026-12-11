# Kept between demos (ECR images, OIDC deploy roles). demo-down does not destroy this component.
variable "github_repository" {
  type = string
}

module "cicd" {
  source            = "../../../modules/cicd"
  name_prefix       = local.name_prefix
  github_repository = var.github_repository
}

output "repository_urls" {
  value = module.cicd.repository_urls
}

output "deploy_role_arns" {
  value = module.cicd.deploy_role_arns
}
