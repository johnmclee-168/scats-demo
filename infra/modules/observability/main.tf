# Observability (NFR-11) within the free tier where possible: one dashboard (max 3 are free), a few
# alarms on AWS-native metrics plus the gateway's heartbeat-age metric, Glue job failures via
# EventBridge, everything notifying one SNS email topic.
variable "name_prefix" {
  type = string
}

variable "alert_emails" {
  type      = list(string)
  sensitive = true
}

variable "alb_arn_suffix" {
  type = string
}

variable "target_group_arn_suffixes" {
  type = map(string)
}

variable "stream_name" {
  type = string
}

variable "firehose_name" {
  type = string
}

variable "glue_job_name" {
  type = string
}

variable "athena_workgroup" {
  type = string
}

variable "db_identifier" {
  type = string
}

data "aws_region" "current" {}

resource "aws_sns_topic" "alerts" {
  name = "${var.name_prefix}-alerts"
}

resource "aws_sns_topic_subscription" "email" {
  for_each  = toset(nonsensitive(var.alert_emails))
  topic_arn = aws_sns_topic.alerts.arn
  protocol  = "email"
  endpoint  = each.value
}

data "aws_iam_policy_document" "events_publish" {
  statement {
    actions   = ["sns:Publish"]
    resources = [aws_sns_topic.alerts.arn]
    principals {
      type        = "Service"
      identifiers = ["events.amazonaws.com", "cloudwatch.amazonaws.com"]
    }
  }
}

resource "aws_sns_topic_policy" "alerts" {
  arn    = aws_sns_topic.alerts.arn
  policy = data.aws_iam_policy_document.events_publish.json
}

locals {
  alarms = {
    api-5xx = {
      namespace = "AWS/ApplicationELB", metric = "HTTPCode_Target_5XX_Count", stat = "Sum", threshold = 5, op = "GreaterThanThreshold",
      dims      = { LoadBalancer = var.alb_arn_suffix }, desc = "API 5xx responses (runbook section 6)"
    }
    kinesis-iterator-age = {
      namespace = "AWS/Kinesis", metric = "GetRecords.IteratorAgeMilliseconds", stat = "Maximum", threshold = 300000, op = "GreaterThanThreshold",
      dims      = { StreamName = var.stream_name }, desc = "Firehose is more than 5 minutes behind the stream (runbook section 3)"
    }
    firehose-delivery = {
      namespace = "AWS/Firehose", metric = "DeliveryToS3.Success", stat = "Minimum", threshold = 1, op = "LessThanThreshold",
      dims      = { DeliveryStreamName = var.firehose_name }, desc = "Firehose failed to deliver to S3 (runbook section 3)"
    }
    heartbeat-age = {
      namespace = "scats-demo", metric = "scats.status.heartbeat.age.max", stat = "Maximum", threshold = 30, op = "GreaterThanThreshold",
      dims      = { application = "status-processor" }, desc = "A site has not sent a heartbeat for 30 s (runbook section 1)"
    }
  }
}

resource "aws_cloudwatch_metric_alarm" "alarms" {
  for_each            = local.alarms
  alarm_name          = "${var.name_prefix}-${each.key}"
  alarm_description   = each.value.desc
  namespace           = each.value.namespace
  metric_name         = each.value.metric
  statistic           = each.value.stat
  dimensions          = each.value.dims
  period              = 300
  evaluation_periods  = 1
  threshold           = each.value.threshold
  comparison_operator = each.value.op
  treat_missing_data  = "notBreaching"
  alarm_actions       = [aws_sns_topic.alerts.arn]
  ok_actions          = [aws_sns_topic.alerts.arn]
}

resource "aws_cloudwatch_metric_alarm" "api_p95" {
  alarm_name          = "${var.name_prefix}-api-p95"
  alarm_description   = "API p95 above 200 ms (NFR-02)"
  namespace           = "AWS/ApplicationELB"
  metric_name         = "TargetResponseTime"
  extended_statistic  = "p95"
  dimensions          = { LoadBalancer = var.alb_arn_suffix }
  period              = 300
  evaluation_periods  = 2
  threshold           = 0.2
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"
  alarm_actions       = [aws_sns_topic.alerts.arn]
}

resource "aws_cloudwatch_event_rule" "glue_failed" {
  name        = "${var.name_prefix}-glue-failed"
  description = "Glue curation job failed or timed out (runbook section 4)"
  event_pattern = jsonencode({
    source        = ["aws.glue"]
    "detail-type" = ["Glue Job State Change"]
    detail        = { jobName = [var.glue_job_name], state = ["FAILED", "TIMEOUT", "ERROR"] }
  })
}

resource "aws_cloudwatch_event_target" "glue_failed" {
  rule = aws_cloudwatch_event_rule.glue_failed.name
  arn  = aws_sns_topic.alerts.arn
}

resource "aws_cloudwatch_dashboard" "demo" {
  dashboard_name = "${var.name_prefix}-overview"
  dashboard_body = jsonencode({
    widgets = [
      { type = "metric", x = 0, y = 0, width = 12, height = 6, properties = { title = "API p95 latency (s)", region = data.aws_region.current.region, stat = "p95", period = 60, metrics = [["AWS/ApplicationELB", "TargetResponseTime", "LoadBalancer", var.alb_arn_suffix]] } },
      { type = "metric", x = 12, y = 0, width = 12, height = 6, properties = { title = "API 5xx and requests", region = data.aws_region.current.region, stat = "Sum", period = 60, metrics = [["AWS/ApplicationELB", "HTTPCode_Target_5XX_Count", "LoadBalancer", var.alb_arn_suffix], [".", "RequestCount", ".", "."]] } },
      { type = "metric", x = 0, y = 6, width = 12, height = 6, properties = { title = "Heartbeat age max (s)", region = data.aws_region.current.region, stat = "Maximum", period = 60, metrics = [["scats-demo", "scats.status.heartbeat.age.max", "application", "status-processor"]] } },
      { type = "metric", x = 12, y = 6, width = 12, height = 6, properties = { title = "Kafka consumer lag (max records)", region = data.aws_region.current.region, period = 60, metrics = [[{ expression = "SEARCH('{scats-demo} kafka.consumer.fetch.manager.records.lag.max', 'Maximum', 60)", id = "lag" }]] } },
      { type = "metric", x = 0, y = 12, width = 12, height = 6, properties = { title = "Kinesis records in / iterator age", region = data.aws_region.current.region, period = 60, metrics = [["AWS/Kinesis", "IncomingRecords", "StreamName", var.stream_name, { stat = "Sum" }], [".", "GetRecords.IteratorAgeMilliseconds", ".", ".", { stat = "Maximum", yAxis = "right" }]] } },
      { type = "metric", x = 12, y = 12, width = 12, height = 6, properties = { title = "Firehose delivery to S3", region = data.aws_region.current.region, period = 300, metrics = [["AWS/Firehose", "DeliveryToS3.Success", "DeliveryStreamName", var.firehose_name, { stat = "Minimum" }], [".", "DeliveryToS3.Records", ".", ".", { stat = "Sum", yAxis = "right" }]] } },
      { type = "metric", x = 0, y = 18, width = 12, height = 6, properties = { title = "Athena bytes scanned", region = data.aws_region.current.region, stat = "Sum", period = 300, metrics = [["AWS/Athena", "ProcessedBytes", "WorkGroup", var.athena_workgroup]] } },
      { type = "metric", x = 12, y = 18, width = 12, height = 6, properties = { title = "RDS CPU and connections", region = data.aws_region.current.region, stat = "Average", period = 60, metrics = [["AWS/RDS", "CPUUtilization", "DBInstanceIdentifier", var.db_identifier], [".", "DatabaseConnections", ".", ".", { yAxis = "right" }]] } },
    ]
  })
}

output "topic_arn" {
  value = aws_sns_topic.alerts.arn
}
