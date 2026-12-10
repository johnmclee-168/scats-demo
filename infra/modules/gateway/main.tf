# Region gateway (ADR-001, ADR-009): one t4g.small running the field side in Docker Compose (Kafka,
# simulator, status processor, bridge). No inbound ports and no SSH: operators and CI use SSM Run
# Command. IMDSv2 only, encrypted root volume, latest Amazon Linux 2023 (arm64) at each demo-up.
variable "name_prefix" {
  type = string
}

variable "vpc_id" {
  type = string
}

variable "subnet_id" {
  description = "A public subnet (egress through the internet gateway; there is no NAT)."
  type        = string
}

variable "db_clients_sg_id" {
  type = string
}

variable "registry" {
  description = "ECR registry host, for example 123456789012.dkr.ecr.ap-southeast-2.amazonaws.com"
  type        = string
}

variable "tags" {
  description = "Image tags (git SHAs) for the gateway services."
  type        = object({ simulator = string, status_processor = string, bridge = string })
}

variable "stream_arn" {
  type = string
}

variable "lake_bucket" {
  type = string
}

variable "registry_name" {
  description = "Glue Schema Registry name."
  type        = string
  default     = "scats-demo"
}

variable "instance_type" {
  type    = string
  default = "t4g.small"
  validation {
    condition     = contains(["t4g.small", "t4g.medium"], var.instance_type)
    error_message = "t4g.small (or t4g.medium) only, for cost."
  }
}

variable "compose_version" {
  type    = string
  default = "v5.8.1"
}

data "aws_region" "current" {}

data "aws_ssm_parameter" "al2023_arm64" {
  name = "/aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-arm64"
}

resource "random_password" "control_token" {
  length  = 32
  special = false
}

resource "aws_ssm_parameter" "control_token" {
  name  = "/${var.name_prefix}/gateway/control-token"
  type  = "SecureString"
  value = random_password.control_token.result
}

resource "aws_security_group" "gateway" {
  name        = "${var.name_prefix}-gateway"
  description = "Gateway: no inbound; egress for ECR, AWS APIs and RDS"
  vpc_id      = var.vpc_id
}

resource "aws_vpc_security_group_egress_rule" "gateway_out" {
  security_group_id = aws_security_group.gateway.id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "-1"
}

data "aws_iam_policy_document" "ec2_assume" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["ec2.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "gateway" {
  name               = "${var.name_prefix}-gateway"
  assume_role_policy = data.aws_iam_policy_document.ec2_assume.json
}

resource "aws_iam_role_policy_attachment" "ssm" {
  role       = aws_iam_role.gateway.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
}

resource "aws_iam_role_policy" "gateway" {
  name = "field-side"
  role = aws_iam_role.gateway.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["ecr:GetAuthorizationToken"], Resource = "*" },
      { Effect = "Allow", Action = ["ecr:BatchGetImage", "ecr:GetDownloadUrlForLayer", "ecr:BatchCheckLayerAvailability"], Resource = "arn:aws:ecr:*:*:repository/scats-demo/*" },
      { Effect = "Allow", Action = ["kinesis:PutRecords", "kinesis:PutRecord", "kinesis:DescribeStreamSummary"], Resource = var.stream_arn },
      { Effect = "Allow", Action = ["s3:PutObject"], Resource = "arn:aws:s3:::${var.lake_bucket}/landing/*" },
      { Effect = "Allow", Action = ["glue:GetSchemaVersion", "glue:GetSchemaByDefinition", "glue:GetSchema", "glue:GetRegistry"], Resource = "*" },
      { Effect = "Allow", Action = ["ssm:GetParameter"], Resource = "arn:aws:ssm:*:*:parameter/${var.name_prefix}/*" },
      { Effect = "Allow", Action = ["kms:Decrypt"], Resource = "*", Condition = { StringEquals = { "kms:ViaService" = "ssm.${data.aws_region.current.region}.amazonaws.com" } } },
      { Effect = "Allow", Action = ["cloudwatch:PutMetricData"], Resource = "*", Condition = { StringEquals = { "cloudwatch:namespace" = "scats-demo" } } },
    ]
  })
}

resource "aws_iam_instance_profile" "gateway" {
  name = "${var.name_prefix}-gateway"
  role = aws_iam_role.gateway.name
}

locals {
  repo = "${path.module}/../../.."
  user_data = templatefile("${path.module}/cloud-init.yaml.tftpl", {
    name_prefix          = var.name_prefix
    region               = data.aws_region.current.region
    registry             = var.registry
    stream_arn           = var.stream_arn
    lake_bucket          = var.lake_bucket
    registry_name        = var.registry_name
    tag_simulator        = var.tags.simulator
    tag_status_processor = var.tags.status_processor
    tag_bridge           = var.tags.bridge
    compose_version      = var.compose_version
    compose_b64          = filebase64("${local.repo}/deploy/gateway/docker-compose.gateway.yml")
    topics_b64           = filebase64("${local.repo}/docker/kafka/create-topics.sh")
    refresh_b64          = filebase64("${local.repo}/deploy/gateway/refresh-env.sh")
    up_b64               = filebase64("${local.repo}/deploy/gateway/up.sh")
    replay_b64           = filebase64("${local.repo}/deploy/gateway/replay-bridge.sh")
  })
}

resource "aws_instance" "gateway" {
  ami                         = data.aws_ssm_parameter.al2023_arm64.value
  instance_type               = var.instance_type
  subnet_id                   = var.subnet_id
  vpc_security_group_ids      = [aws_security_group.gateway.id, var.db_clients_sg_id]
  associate_public_ip_address = true # egress without a NAT gateway; no inbound rules
  iam_instance_profile        = aws_iam_instance_profile.gateway.name
  user_data_base64            = base64gzip(local.user_data)
  user_data_replace_on_change = true

  metadata_options {
    http_tokens                 = "required" # IMDSv2 only
    http_put_response_hop_limit = 2          # containers may use the instance role
  }

  root_block_device {
    volume_type = "gp3"
    volume_size = 20
    encrypted   = true
  }

  tags = { Name = "${var.name_prefix}-gateway" }
}

resource "aws_ssm_parameter" "instance_id" {
  name  = "/${var.name_prefix}/gateway/instance_id"
  type  = "String"
  value = aws_instance.gateway.id
}

output "instance_id" {
  value = aws_instance.gateway.id
}
