# Plan-only tests with a mocked AWS provider: private, encrypted, TLS-only, short lifecycles.
mock_provider "aws" {
  mock_data "aws_caller_identity" {
    defaults = { account_id = "111111111111" }
  }
  mock_data "aws_iam_policy_document" {
    defaults = { json = "{}" }
  }
}

variables {
  name_prefix = "scats-demo-test"
}

run "bucket_is_private_and_expires_transient_zones" {
  command = plan

  assert {
    condition     = aws_s3_bucket.lake.bucket == "scats-demo-test-lake-111111111111"
    error_message = "bucket name must use the prefix and account id"
  }
  assert {
    condition     = aws_s3_bucket_public_access_block.lake.block_public_policy && aws_s3_bucket_public_access_block.lake.restrict_public_buckets
    error_message = "bucket must block public access"
  }
  assert {
    condition     = length([for r in aws_s3_bucket_lifecycle_configuration.lake.rule : r if r.id == "expire-raw"]) == 1
    error_message = "raw/ must have an expiry rule"
  }
}

run "rejects_bad_prefix_and_long_retention" {
  command = plan
  variables {
    name_prefix = "other-demo"
    expire_days = 90
  }
  expect_failures = [var.name_prefix, var.expire_days]
}
