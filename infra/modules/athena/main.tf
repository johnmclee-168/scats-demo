# Athena workgroup with enforced settings: results in the lake (S3-managed encryption, 7-day
# lifecycle), a per-query scan limit, CloudWatch metrics. Named queries mirror the API templates.
resource "aws_athena_workgroup" "this" {
  name          = "scats-demo"
  force_destroy = true

  configuration {
    enforce_workgroup_configuration    = true
    publish_cloudwatch_metrics_enabled = true
    bytes_scanned_cutoff_per_query     = var.bytes_scanned_cutoff

    engine_version {
      selected_engine_version = "Athena engine version 3"
    }

    result_configuration {
      output_location = "s3://${var.lake_bucket}/athena-results/"
      encryption_configuration {
        encryption_option = "SSE_S3"
      }
    }
  }
}

resource "aws_athena_named_query" "templates" {
  for_each    = toset(["T1", "T2", "T3", "T4"])
  name        = "scats-demo ${each.key}"
  workgroup   = aws_athena_workgroup.this.id
  database    = var.database
  description = "Insights API template ${each.key} (parameters are passed as execution parameters)."
  query       = replace(replace(replace(file("${var.query_dir}/${each.key}.sql"), "$${db}", var.database), "$${limit}", "10"), "$${days}", "7")
}

resource "aws_ssm_parameter" "workgroup" {
  name  = "/${var.name_prefix}/athena/workgroup"
  type  = "String"
  value = aws_athena_workgroup.this.name
}
