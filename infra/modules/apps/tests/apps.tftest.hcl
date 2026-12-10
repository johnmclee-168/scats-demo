# Plan-only: smallest sizes, private encrypted RDS, ALB locked to CloudFront + secret header,
# circuit-breaker rollback, ARM64 tasks.
mock_provider "aws" {
  mock_data "aws_region" {
    defaults = { region = "ap-southeast-2" }
  }
  mock_data "aws_ec2_managed_prefix_list" {
    defaults = { id = "pl-12345678" }
  }
  mock_data "aws_iam_policy_document" {
    defaults = { json = "{}" }
  }
}
mock_provider "random" {}

variables {
  name_prefix        = "scats-demo-test"
  vpc_id             = "vpc-1"
  public_subnet_ids  = ["subnet-a", "subnet-b"]
  private_subnet_ids = ["subnet-c", "subnet-d"]
  images             = { site_api = "repo/site-api:abc", insights_api = "repo/insights-api:abc", arcgis_stub = "repo/arcgis-stub:abc" }
  oidc               = { issuer = "https://issuer", jwk_set_uri = "https://issuer/.well-known/jwks.json", scope_prefix = "scats-demo/" }
  lake_bucket        = "lake"
  athena_workgroup   = "scats-demo"
  glue_database      = "scats_demo_curated"
}

run "cheap_and_locked_down" {
  command = plan

  assert {
    condition     = aws_db_instance.this.instance_class == "db.t4g.micro" && !aws_db_instance.this.publicly_accessible && !aws_db_instance.this.multi_az && aws_db_instance.this.storage_encrypted
    error_message = "RDS must be micro, private, single-AZ, encrypted"
  }
  assert {
    condition     = aws_vpc_security_group_ingress_rule.alb_from_cloudfront.prefix_list_id == "pl-12345678"
    error_message = "ALB ingress must come from the CloudFront prefix list only"
  }
  assert {
    condition     = alltrue([for s in aws_ecs_service.apps : s.deployment_circuit_breaker[0].rollback])
    error_message = "services must roll back automatically"
  }
  assert {
    condition     = alltrue([for t in aws_ecs_task_definition.apps : t.runtime_platform[0].cpu_architecture == "ARM64" && t.cpu == "256"])
    error_message = "tasks must be ARM64 with 0.25 vCPU"
  }
  assert {
    condition     = aws_lb_listener.http.default_action[0].type == "fixed-response"
    error_message = "requests without the origin header must get 403"
  }
}

run "rejects_large_database" {
  command = plan
  variables {
    db_instance_class = "db.r6g.large"
  }
  expect_failures = [var.db_instance_class]
}
