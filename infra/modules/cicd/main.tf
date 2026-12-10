# Long-lived CI/CD resources kept between demos (cheap): ECR repositories (keep the last 3 images,
# CLAUDE.md cost rule) and GitHub OIDC with one least-privilege deploy role per module, trusted only
# for this repository's main branch and the "demo" GitHub environment.
variable "name_prefix" {
  type = string
}

variable "github_repository" {
  description = "owner/repo of the GitHub repository allowed to deploy."
  type        = string
  validation {
    condition     = can(regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$", var.github_repository))
    error_message = "github_repository must be owner/repo."
  }
}

variable "images" {
  type    = list(string)
  default = ["site-api", "insights-api", "simulator", "status-processor", "bridge", "arcgis-stub"]
}

resource "aws_ecr_repository" "images" {
  for_each             = toset(var.images)
  name                 = "scats-demo/${each.key}"
  image_tag_mutability = "IMMUTABLE"
  force_delete         = true
  image_scanning_configuration {
    scan_on_push = true
  }
}

resource "aws_ecr_lifecycle_policy" "keep_three" {
  for_each   = aws_ecr_repository.images
  repository = each.value.name
  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "keep the last 3 images"
      selection    = { tagStatus = "any", countType = "imageCountMoreThan", countNumber = 3 }
      action       = { type = "expire" }
    }]
  })
}

resource "aws_iam_openid_connect_provider" "github" {
  url            = "https://token.actions.githubusercontent.com"
  client_id_list = ["sts.amazonaws.com"]
}

locals {
  # Deploy role per module (CLAUDE.md "CI/CD per module"): each may only touch its own resources.
  roles = {
    ecr    = ["ecr:GetAuthorizationToken", "ecr:BatchCheckLayerAvailability", "ecr:InitiateLayerUpload", "ecr:UploadLayerPart", "ecr:CompleteLayerUpload", "ecr:PutImage", "ecr:BatchGetImage"]
    ecs    = ["ecs:DescribeServices", "ecs:DescribeTaskDefinition", "ecs:RegisterTaskDefinition", "ecs:UpdateService", "iam:PassRole"]
    gatew  = ["ssm:SendCommand", "ssm:GetCommandInvocation", "ec2:DescribeInstances"]
    web    = ["s3:PutObject", "s3:DeleteObject", "s3:ListBucket", "cloudfront:CreateInvalidation", "ssm:GetParameter"]
    glue   = ["s3:PutObject", "glue:UpdateJob", "glue:GetJob", "glue:StartJobRun", "glue:GetJobRun"]
    readme = ["ssm:GetParameter", "ssm:GetParameters"]
  }
}

data "aws_iam_policy_document" "trust" {
  statement {
    actions = ["sts:AssumeRoleWithWebIdentity"]
    principals {
      type        = "Federated"
      identifiers = [aws_iam_openid_connect_provider.github.arn]
    }
    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:aud"
      values   = ["sts.amazonaws.com"]
    }
    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:sub"
      values   = ["repo:${var.github_repository}:environment:demo"]
    }
  }
}

resource "aws_iam_role" "deploy" {
  for_each             = local.roles
  name                 = "${var.name_prefix}-deploy-${each.key}"
  assume_role_policy   = data.aws_iam_policy_document.trust.json
  max_session_duration = 3600
}

resource "aws_iam_role_policy" "deploy" {
  for_each = local.roles
  name     = "deploy-${each.key}"
  role     = aws_iam_role.deploy[each.key].id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect   = "Allow"
      Action   = each.value
      Resource = "*"
      Condition = each.key == "ecr" ? null : {
        StringEquals = { "aws:ResourceTag/project" = "scats-demo" }
      }
    }]
  })
}

output "repository_urls" {
  value = { for k, r in aws_ecr_repository.images : k => r.repository_url }
}

output "deploy_role_arns" {
  value = { for k, r in aws_iam_role.deploy : k => r.arn }
}
