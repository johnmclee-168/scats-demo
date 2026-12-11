# Plan-only: provisioned single shard, AWS-managed encryption, raw/ partitioned by day and hour.
mock_provider "aws" {
  mock_data "aws_iam_policy_document" {
    defaults = { json = "{}" }
  }
  mock_data "aws_region" {
    defaults = { region = "ap-southeast-2" }
  }
}

variables {
  name_prefix     = "scats-demo-test"
  lake_bucket_arn = "arn:aws:s3:::scats-demo-test-lake"
}

run "single_provisioned_shard_into_raw" {
  command = plan

  assert {
    condition     = aws_kinesis_stream.events.shard_count == 1 && aws_kinesis_stream.events.stream_mode_details[0].stream_mode == "PROVISIONED"
    error_message = "stream must be provisioned with one shard"
  }
  assert {
    condition     = aws_kinesis_stream.events.kms_key_id == "alias/aws/kinesis"
    error_message = "stream must use the AWS-managed key"
  }
  assert {
    condition     = startswith(aws_kinesis_firehose_delivery_stream.raw.extended_s3_configuration[0].prefix, "raw/dt=")
    error_message = "Firehose must write raw/dt=.../hour=..."
  }
}

run "caps_shards_for_cost" {
  command = plan
  variables {
    shard_count = 4
  }
  expect_failures = [var.shard_count]
}
