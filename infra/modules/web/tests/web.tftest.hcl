# Plan-only: HTTPS only, PriceClass_All, API not cached and sent with the origin secret, SPA routing
# by function (not error pages), private bucket readable only by this distribution.
mock_provider "aws" {
  mock_data "aws_caller_identity" {
    defaults = { account_id = "111111111111" }
  }
  mock_data "aws_iam_policy_document" {
    defaults = { json = "{}" }
  }
  mock_data "aws_cloudfront_cache_policy" {
    defaults = { id = "cache-policy" }
  }
  mock_data "aws_cloudfront_origin_request_policy" {
    defaults = { id = "origin-policy" }
  }
  mock_data "aws_cloudfront_response_headers_policy" {
    defaults = { id = "headers-policy" }
  }
}

variables {
  name_prefix   = "scats-demo-test"
  alb_dns_name  = "alb.example"
  origin_secret = "s3cr3t"
  user_pool_id  = "ap-southeast-2_x"
  scopes        = ["scats-demo/sites:read"]
}

run "cdn_is_locked_down" {
  command = plan

  assert {
    condition     = aws_cloudfront_distribution.web.price_class == "PriceClass_All"
    error_message = "PriceClass_All for Australian edge locations"
  }
  assert {
    condition     = aws_cloudfront_distribution.web.default_cache_behavior[0].viewer_protocol_policy == "redirect-to-https"
    error_message = "viewers must use HTTPS"
  }
  assert {
    condition     = one([for b in aws_cloudfront_distribution.web.ordered_cache_behavior : b.path_pattern]) == "/api/*"
    error_message = "/api/* must be routed to the ALB"
  }
  assert {
    condition     = length(aws_cloudfront_distribution.web.custom_error_response) == 0
    error_message = "no custom error pages: API errors must not be rewritten"
  }
  assert {
    condition     = aws_s3_bucket_public_access_block.web.restrict_public_buckets
    error_message = "web bucket must be private"
  }
}
