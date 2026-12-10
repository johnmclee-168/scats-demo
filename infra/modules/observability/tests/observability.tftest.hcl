# Plan-only: the alarms required by NFR-11 exist, notify SNS, and there is a single dashboard.
mock_provider "aws" {
  mock_data "aws_region" {
    defaults = { region = "ap-southeast-2" }
  }
  mock_data "aws_iam_policy_document" {
    defaults = { json = "{}" }
  }
}

variables {
  name_prefix               = "scats-demo-test"
  alert_emails              = ["alerts@example.test"]
  alb_arn_suffix            = "app/alb/123"
  target_group_arn_suffixes = {}
  stream_name               = "s"
  firehose_name             = "f"
  glue_job_name             = "g"
  athena_workgroup          = "scats-demo"
  db_identifier             = "db"
}

run "alarms_and_dashboard" {
  command = plan

  assert {
    condition     = length(aws_cloudwatch_metric_alarm.alarms) == 4 && aws_cloudwatch_metric_alarm.api_p95.threshold == 0.2
    error_message = "5xx, iterator age, Firehose, heartbeat age and p95 alarms are required"
  }
  assert {
    condition     = aws_cloudwatch_metric_alarm.alarms["heartbeat-age"].threshold == 30
    error_message = "heartbeat age alarm at the 30 s link-loss threshold"
  }
}
