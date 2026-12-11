# Identity for the demo (FR-11): Cognito user pool with groups viewer < operator < admin (the APIs
# expand the hierarchy), a resource server with the demo scopes, the classic hosted UI on a prefix
# domain, test users with random passwords in SSM SecureString, and an e2e client for the code flow.
# The web app client is created by the web component (it needs the CloudFront URL).
variable "name_prefix" {
  type = string
}

resource "random_id" "domain" {
  byte_length = 3
}

resource "aws_cognito_user_pool" "this" {
  name                     = "${var.name_prefix}-users"
  deletion_protection      = "INACTIVE"
  auto_verified_attributes = ["email"]
  admin_create_user_config {
    allow_admin_create_user_only = true
  }
  password_policy {
    minimum_length    = 14
    require_lowercase = true
    require_uppercase = true
    require_numbers   = true
    require_symbols   = false
  }
}

resource "aws_cognito_user_pool_domain" "this" {
  domain                = "scats-demo-${random_id.domain.hex}"
  user_pool_id          = aws_cognito_user_pool.this.id
  managed_login_version = 1 # classic hosted UI
}

resource "aws_cognito_resource_server" "api" {
  identifier   = "scats-demo"
  name         = "John Lee SCATS Demo APIs"
  user_pool_id = aws_cognito_user_pool.this.id
  dynamic "scope" {
    for_each = { "sites:read" = "Read sites", "insights:read" = "Run insight templates", "notes:write" = "Write site notes", "priority:write" = "Request priority (unused)" }
    content {
      scope_name        = scope.key
      scope_description = scope.value
    }
  }
}

resource "aws_cognito_user_group" "roles" {
  for_each     = toset(["viewer", "operator", "admin"])
  name         = each.key
  user_pool_id = aws_cognito_user_pool.this.id
}

resource "random_password" "users" {
  for_each    = toset(["viewer", "operator", "admin"])
  length      = 20
  min_upper   = 2
  min_lower   = 2
  min_numeric = 2
  special     = false
}

resource "aws_cognito_user" "users" {
  for_each     = random_password.users
  user_pool_id = aws_cognito_user_pool.this.id
  username     = each.key
  password     = each.value.result
  attributes = {
    email          = "${each.key}@example.test"
    email_verified = true
  }
}

resource "aws_cognito_user_in_group" "users" {
  for_each     = aws_cognito_user.users
  user_pool_id = aws_cognito_user_pool.this.id
  group_name   = aws_cognito_user_group.roles[each.key].name
  username     = each.value.username
}

resource "aws_ssm_parameter" "passwords" {
  for_each = random_password.users
  name     = "/${var.name_prefix}/auth/${each.key}-password"
  type     = "SecureString" # AWS-managed key, free standard tier
  value    = each.value.result
}

locals {
  scopes = [for s in aws_cognito_resource_server.api.scope : "scats-demo/${s.scope_name}"]
}

resource "aws_cognito_user_pool_client" "e2e" {
  name                                 = "${var.name_prefix}-e2e"
  user_pool_id                         = aws_cognito_user_pool.this.id
  generate_secret                      = false
  allowed_oauth_flows_user_pool_client = true
  allowed_oauth_flows                  = ["code"]
  allowed_oauth_scopes                 = concat(["openid"], local.scopes)
  callback_urls                        = ["http://localhost:65535/callback"]
  supported_identity_providers         = ["COGNITO"]
  explicit_auth_flows                  = ["ALLOW_REFRESH_TOKEN_AUTH"]
  access_token_validity                = 60
  token_validity_units {
    access_token = "minutes"
  }
}

resource "aws_ssm_parameter" "outputs" {
  for_each = {
    user_pool_id  = aws_cognito_user_pool.this.id
    issuer        = "https://${aws_cognito_user_pool.this.endpoint}"
    domain        = "${aws_cognito_user_pool_domain.this.domain}.auth.${data.aws_region.current.region}.amazoncognito.com"
    e2e_client_id = aws_cognito_user_pool_client.e2e.id
  }
  name  = "/${var.name_prefix}/auth/${each.key}"
  type  = "String"
  value = each.value
}

data "aws_region" "current" {}

output "user_pool_id" {
  value = aws_cognito_user_pool.this.id
}

output "issuer" {
  value = "https://${aws_cognito_user_pool.this.endpoint}"
}

output "scopes" {
  value = local.scopes
}
