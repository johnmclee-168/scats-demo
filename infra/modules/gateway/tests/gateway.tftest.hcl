# Plan-only: small Graviton instance, IMDSv2, encrypted root, no inbound rules, secrets not in user data.
mock_provider "aws" {
  mock_data "aws_region" {
    defaults = { region = "ap-southeast-2" }
  }
  mock_data "aws_ssm_parameter" {
    defaults = { value = "ami-12345678" }
  }
  mock_data "aws_iam_policy_document" {
    defaults = { json = "{}" }
  }
}
mock_provider "random" {}

variables {
  name_prefix      = "scats-demo-test"
  vpc_id           = "vpc-1"
  subnet_id        = "subnet-a"
  db_clients_sg_id = "sg-1"
  registry         = "111111111111.dkr.ecr.ap-southeast-2.amazonaws.com"
  tags             = { simulator = "abc", status_processor = "abc", bridge = "abc" }
  stream_arn       = "arn:aws:kinesis:ap-southeast-2:111111111111:stream/x"
  lake_bucket      = "lake"
}

run "small_hardened_gateway" {
  command = plan

  assert {
    condition     = aws_instance.gateway.instance_type == "t4g.small" && aws_instance.gateway.metadata_options[0].http_tokens == "required"
    error_message = "t4g.small with IMDSv2 only"
  }
  assert {
    condition     = aws_instance.gateway.root_block_device[0].encrypted
    error_message = "root volume must be encrypted"
  }
  assert {
    condition     = !strcontains(local.user_data, "DB_PASSWORD=") && strcontains(local.user_data, "refresh-env.sh")
    error_message = "secrets must be fetched at boot, not placed in user data"
  }
}

run "rejects_large_instance" {
  command = plan
  variables {
    instance_type = "m7g.xlarge"
  }
  expect_failures = [var.instance_type]
}
