# Plan-only: USD 100 project budget (alerts 50/75/90% actual, 100% forecast) and USD 5 daily.
mock_provider "aws" {}

variables {
  alert_emails = ["alerts@example.test"]
}

run "budgets_match_the_cost_rule" {
  command = plan

  assert {
    condition     = aws_budgets_budget.project.limit_amount == "100" && aws_budgets_budget.project.limit_unit == "USD"
    error_message = "project budget must be USD 100"
  }
  assert {
    condition     = length(aws_budgets_budget.project.notification) == 4
    error_message = "project budget needs 50/75/90% actual and 100% forecast alerts"
  }
  assert {
    condition     = aws_budgets_budget.daily.time_unit == "DAILY" && aws_budgets_budget.daily.limit_amount == "5"
    error_message = "daily budget must be USD 5"
  }
}

run "requires_an_alert_email" {
  command = plan
  variables {
    alert_emails = []
  }
  expect_failures = [var.alert_emails]
}
