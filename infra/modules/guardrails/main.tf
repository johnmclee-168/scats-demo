# Cost guardrails, created before anything else (CLAUDE.md "Cost control"): a project budget with
# alerts at 50/75/90% of actual spend and 100% of forecast, and a daily budget for demo days.
# The first two AWS Budgets are free.
resource "aws_budgets_budget" "project" {
  name         = "scats-demo-project-usd-${var.project_limit_usd}"
  budget_type  = "COST"
  limit_amount = tostring(var.project_limit_usd)
  limit_unit   = "USD"
  time_unit    = "ANNUALLY"

  dynamic "notification" {
    for_each = [50, 75, 90]
    content {
      comparison_operator        = "GREATER_THAN"
      threshold                  = notification.value
      threshold_type             = "PERCENTAGE"
      notification_type          = "ACTUAL"
      subscriber_email_addresses = var.alert_emails
    }
  }

  notification {
    comparison_operator        = "GREATER_THAN"
    threshold                  = 100
    threshold_type             = "PERCENTAGE"
    notification_type          = "FORECASTED"
    subscriber_email_addresses = var.alert_emails
  }
}

resource "aws_budgets_budget" "daily" {
  name         = "scats-demo-daily-usd-${var.daily_limit_usd}"
  budget_type  = "COST"
  limit_amount = tostring(var.daily_limit_usd)
  limit_unit   = "USD"
  time_unit    = "DAILY"

  notification {
    comparison_operator        = "GREATER_THAN"
    threshold                  = 100
    threshold_type             = "PERCENTAGE"
    notification_type          = "ACTUAL"
    subscriber_email_addresses = var.alert_emails
  }
}
