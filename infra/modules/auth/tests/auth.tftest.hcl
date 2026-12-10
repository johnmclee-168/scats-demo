# Plan-only: admin-created users only, three role groups, demo scopes, passwords in SecureString.
mock_provider "aws" {
  mock_data "aws_region" {
    defaults = { region = "ap-southeast-2" }
  }
}
mock_provider "random" {}

variables {
  name_prefix = "scats-demo-test"
}

run "users_groups_and_scopes" {
  command = plan

  assert {
    condition     = aws_cognito_user_pool.this.admin_create_user_config[0].allow_admin_create_user_only
    error_message = "self sign-up must be disabled"
  }
  assert {
    condition     = length(aws_cognito_user_group.roles) == 3
    error_message = "viewer, operator and admin groups"
  }
  assert {
    condition     = alltrue([for p in aws_ssm_parameter.passwords : p.type == "SecureString"])
    error_message = "test passwords must be SecureString"
  }
}
