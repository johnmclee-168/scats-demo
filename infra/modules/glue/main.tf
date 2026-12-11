# Glue: curated database, Schema Registry (BACKWARD compatibility, schemas from /schemas/avro),
# and the curation job (Glue 5, PySpark, FLEX, 2 x G.1X, 10-minute timeout, bookmarks on,
# NO schedule: runs are started on demand for cost). Iceberg tables are created by the job.
locals {
  events = {
    DetectorCount   = 2
    CycleReport     = 1
    ControllerEvent = 1
    Heartbeat       = 1
  }
}

resource "aws_glue_catalog_database" "curated" {
  name        = var.database
  description = "John Lee SCATS Demo curated Iceberg tables (synthetic data)."
}

resource "aws_glue_registry" "events" {
  registry_name = "scats-demo"
  description   = "Avro schemas of the field events (synthetic data)."
}

resource "aws_glue_schema" "events" {
  for_each          = local.events
  schema_name       = "scats-demo-${each.key}"
  registry_arn      = aws_glue_registry.events.arn
  data_format       = "AVRO"
  compatibility     = "BACKWARD"
  schema_definition = file("${var.schema_dir}/${each.key}.v${each.value}.avsc")
}

data "aws_iam_policy_document" "glue_assume" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["glue.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "job" {
  name               = "${var.name_prefix}-glue-job"
  assume_role_policy = data.aws_iam_policy_document.glue_assume.json
}

resource "aws_iam_role_policy_attachment" "service" {
  role       = aws_iam_role.job.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AWSGlueServiceRole"
}

data "aws_iam_policy_document" "job" {
  statement {
    sid       = "LakeReadWrite"
    actions   = ["s3:GetObject", "s3:PutObject", "s3:DeleteObject", "s3:ListBucket"]
    resources = [var.lake_bucket_arn, "${var.lake_bucket_arn}/*"]
  }
  statement {
    sid       = "Catalog"
    actions   = ["glue:GetDatabase", "glue:GetTable", "glue:GetTables", "glue:CreateTable", "glue:UpdateTable", "glue:GetPartitions", "glue:BatchCreatePartition"]
    resources = ["*"]
  }
}

resource "aws_iam_role_policy" "job" {
  name   = "lake-and-catalog"
  role   = aws_iam_role.job.id
  policy = data.aws_iam_policy_document.job.json
}

resource "aws_glue_job" "curate" {
  name              = "${var.name_prefix}-curate"
  role_arn          = aws_iam_role.job.arn
  glue_version      = "5.0"
  worker_type       = "G.1X"
  number_of_workers = var.workers
  execution_class   = "FLEX"
  timeout           = 10
  max_retries       = 0

  command {
    name            = "glueetl"
    python_version  = "3"
    script_location = "s3://${var.lake_bucket}/glue/${var.script_version}/curate.py"
  }

  default_arguments = {
    "--job-language"                     = "python"
    "--job-bookmark-option"              = "job-bookmark-enable"
    "--datalake-formats"                 = "iceberg"
    "--extra-py-files"                   = "s3://${var.lake_bucket}/glue/${var.script_version}/scats_glue.zip"
    "--enable-metrics"                   = "true"
    "--enable-continuous-cloudwatch-log" = "true"
    "--LAKE_BUCKET"                      = var.lake_bucket
    "--DATABASE"                         = var.database
    "--DATE"                             = ""
    "--DQ_RULESET_S3"                    = "s3://${var.lake_bucket}/glue/${var.script_version}/curated.dqdl"
    "--conf"                             = "spark.sql.extensions=org.apache.iceberg.spark.extensions.IcebergSparkSessionExtensions --conf spark.sql.catalog.glue_catalog=org.apache.iceberg.spark.SparkCatalog --conf spark.sql.catalog.glue_catalog.catalog-impl=org.apache.iceberg.aws.glue.GlueCatalog --conf spark.sql.catalog.glue_catalog.warehouse=s3://${var.lake_bucket}/curated/ --conf spark.sql.catalog.glue_catalog.io-impl=org.apache.iceberg.aws.s3.S3FileIO"
  }
}

resource "aws_ssm_parameter" "outputs" {
  for_each = {
    job_name = aws_glue_job.curate.name
    database = aws_glue_catalog_database.curated.name
    registry = aws_glue_registry.events.registry_name
  }
  name  = "/${var.name_prefix}/glue/${each.key}"
  type  = "String"
  value = each.value
}
