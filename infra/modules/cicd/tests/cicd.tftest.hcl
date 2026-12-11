# Plan-only: immutable, scanned ECR repos with a keep-3 lifecycle; OIDC trust limited to the repo's
# "demo" environment.
mock_provider "aws" {
  mock_data "aws_iam_policy_document" {
    defaults = { json = "{}" }
  }
}

variables {
  name_prefix       = "scats-demo-test"
  github_repository = "someone/scats-demo"
}

run "registry_and_deploy_roles" {
  command = plan

  assert {
    condition     = alltrue([for r in aws_ecr_repository.images : r.image_tag_mutability == "IMMUTABLE"])
    error_message = "image tags must be immutable (git SHA promotion)"
  }
  assert {
    condition     = length(aws_iam_role.deploy) == 7
    error_message = "one deploy role per module"
  }
}

run "rejects_bad_repository" {
  command = plan
  variables {
    github_repository = "not a repo"
  }
  expect_failures = [var.github_repository]
}
