# Plan-only: enforced workgroup with a 100 MB scan limit and encrypted results.
mock_provider "aws" {}

variables {
  name_prefix = "scats-demo-test"
  lake_bucket = "scats-demo-test-lake"
  query_dir   = "../../../insights-api/src/main/resources/athena"
}

run "scan_limited_enforced_workgroup" {
  command = plan

  assert {
    condition     = aws_athena_workgroup.this.configuration[0].bytes_scanned_cutoff_per_query == 104857600
    error_message = "workgroup must cap scans at 100 MB"
  }
  assert {
    condition     = aws_athena_workgroup.this.configuration[0].enforce_workgroup_configuration
    error_message = "workgroup settings must be enforced"
  }
  assert {
    condition     = strcontains(aws_athena_named_query.templates["T1"].query, "scats_demo_curated.site_hourly")
    error_message = "named queries must target the curated database"
  }
}

run "rejects_huge_scan_limit" {
  command = plan
  variables {
    bytes_scanned_cutoff = 10737418240
  }
  expect_failures = [var.bytes_scanned_cutoff]
}
