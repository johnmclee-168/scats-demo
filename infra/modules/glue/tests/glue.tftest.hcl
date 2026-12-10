# Plan-only: Glue 5 Flex job with bookmarks and no schedule; BACKWARD-compatible schemas.
mock_provider "aws" {
  mock_data "aws_iam_policy_document" {
    defaults = { json = "{}" }
  }
}

variables {
  name_prefix     = "scats-demo-test"
  lake_bucket     = "scats-demo-test-lake"
  lake_bucket_arn = "arn:aws:s3:::scats-demo-test-lake"
  schema_dir      = "../../../schemas/avro"
}

run "cheap_flex_job_with_bookmarks" {
  command = plan

  assert {
    condition     = aws_glue_job.curate.execution_class == "FLEX" && aws_glue_job.curate.number_of_workers == 2 && aws_glue_job.curate.timeout == 10
    error_message = "job must be Flex, 2 workers, 10-minute timeout"
  }
  assert {
    condition     = aws_glue_job.curate.default_arguments["--job-bookmark-option"] == "job-bookmark-enable"
    error_message = "bookmarks must be enabled for incremental runs"
  }
  assert {
    condition     = alltrue([for s in aws_glue_schema.events : s.compatibility == "BACKWARD"])
    error_message = "schemas must be BACKWARD compatible"
  }
  assert {
    condition     = length(aws_glue_schema.events) == 4
    error_message = "all four event schemas must be registered"
  }
}
