# Cloud-side runtime (ADR-009): RDS PostgreSQL 16 (private), ECS Fargate (ARM64) services behind one
# ALB that only accepts CloudFront's origin-facing IP ranges AND a secret header. site-api runs the
# ArcGIS stub as a sidecar (synthetic LGA boundaries). Services roll back automatically on failure.
data "aws_region" "current" {}

data "aws_ec2_managed_prefix_list" "cloudfront" {
  name = "com.amazonaws.global.cloudfront.origin-facing"
}

resource "random_password" "db" {
  length  = 32
  special = false
}

resource "random_password" "origin_secret" {
  length  = 40
  special = false
}

resource "aws_ssm_parameter" "secrets" {
  for_each = {
    db-password   = random_password.db.result
    origin-secret = random_password.origin_secret.result
  }
  name  = "/${var.name_prefix}/apps/${each.key}"
  type  = "SecureString"
  value = each.value
}

# ---------- security groups ----------
resource "aws_security_group" "alb" {
  name        = "${var.name_prefix}-alb"
  description = "ALB: HTTP from CloudFront origin-facing ranges only"
  vpc_id      = var.vpc_id
}

resource "aws_vpc_security_group_ingress_rule" "alb_from_cloudfront" {
  security_group_id = aws_security_group.alb.id
  prefix_list_id    = data.aws_ec2_managed_prefix_list.cloudfront.id
  ip_protocol       = "tcp"
  from_port         = 80
  to_port           = 80
}

resource "aws_vpc_security_group_egress_rule" "alb_to_tasks" {
  security_group_id            = aws_security_group.alb.id
  referenced_security_group_id = aws_security_group.tasks.id
  ip_protocol                  = "tcp"
  from_port                    = 8081
  to_port                      = 8082
}

resource "aws_security_group" "tasks" {
  name        = "${var.name_prefix}-api-tasks"
  description = "API tasks: from the ALB only; egress for ECR, AWS APIs and RDS"
  vpc_id      = var.vpc_id
}

resource "aws_vpc_security_group_ingress_rule" "tasks_from_alb" {
  security_group_id            = aws_security_group.tasks.id
  referenced_security_group_id = aws_security_group.alb.id
  ip_protocol                  = "tcp"
  from_port                    = 8081
  to_port                      = 8082
}

resource "aws_vpc_security_group_egress_rule" "tasks_out" {
  security_group_id = aws_security_group.tasks.id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "-1"
}

# Attach this group to anything that may reach the database (API tasks, the gateway).
resource "aws_security_group" "db_clients" {
  name        = "${var.name_prefix}-db-clients"
  description = "Members may connect to RDS"
  vpc_id      = var.vpc_id
}

resource "aws_vpc_security_group_egress_rule" "db_clients_out" {
  security_group_id = aws_security_group.db_clients.id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "-1"
}

resource "aws_security_group" "db" {
  name        = "${var.name_prefix}-db"
  description = "RDS: PostgreSQL from db-clients only"
  vpc_id      = var.vpc_id
}

resource "aws_vpc_security_group_ingress_rule" "db_from_clients" {
  security_group_id            = aws_security_group.db.id
  referenced_security_group_id = aws_security_group.db_clients.id
  ip_protocol                  = "tcp"
  from_port                    = 5432
  to_port                      = 5432
}

# ---------- database ----------
resource "aws_db_subnet_group" "this" {
  name       = "${var.name_prefix}-db"
  subnet_ids = var.private_subnet_ids
}

resource "aws_db_instance" "this" {
  identifier                   = "${var.name_prefix}-db"
  engine                       = "postgres"
  engine_version               = "16"
  instance_class               = var.db_instance_class
  allocated_storage            = 20
  storage_type                 = "gp3"
  storage_encrypted            = true # AWS-managed key
  db_name                      = "scats_demo"
  username                     = "scats_demo"
  password                     = random_password.db.result
  db_subnet_group_name         = aws_db_subnet_group.this.name
  vpc_security_group_ids       = [aws_security_group.db.id]
  publicly_accessible          = false
  multi_az                     = false
  backup_retention_period      = 0
  skip_final_snapshot          = true
  deletion_protection          = false
  performance_insights_enabled = false
  auto_minor_version_upgrade   = true
  apply_immediately            = true
}

# ---------- ECS ----------
resource "aws_ecs_cluster" "this" {
  name = "${var.name_prefix}-apps"
  setting {
    name  = "containerInsights"
    value = "disabled" # cost rule
  }
}

data "aws_iam_policy_document" "ecs_tasks_assume" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["ecs-tasks.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "execution" {
  name               = "${var.name_prefix}-ecs-execution"
  assume_role_policy = data.aws_iam_policy_document.ecs_tasks_assume.json
}

resource "aws_iam_role_policy_attachment" "execution" {
  role       = aws_iam_role.execution.name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AmazonECSTaskExecutionRolePolicy"
}

resource "aws_iam_role_policy" "execution_secrets" {
  name = "read-db-password"
  role = aws_iam_role.execution.id
  policy = jsonencode({
    Version   = "2012-10-17"
    Statement = [{ Effect = "Allow", Action = ["ssm:GetParameters"], Resource = [aws_ssm_parameter.secrets["db-password"].arn] }]
  })
}

resource "aws_iam_role" "site_api" {
  name               = "${var.name_prefix}-site-api"
  assume_role_policy = data.aws_iam_policy_document.ecs_tasks_assume.json
}

resource "aws_iam_role" "insights_api" {
  name               = "${var.name_prefix}-insights-api"
  assume_role_policy = data.aws_iam_policy_document.ecs_tasks_assume.json
}

resource "aws_iam_role_policy" "insights_api" {
  name = "athena-templates"
  role = aws_iam_role.insights_api.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      { Effect = "Allow", Action = ["athena:StartQueryExecution", "athena:GetQueryExecution", "athena:GetQueryResults"], Resource = "arn:aws:athena:*:*:workgroup/${var.athena_workgroup}" },
      { Effect = "Allow", Action = ["glue:GetDatabase", "glue:GetTable", "glue:GetPartitions"], Resource = "*" },
      { Effect = "Allow", Action = ["s3:GetObject", "s3:ListBucket", "s3:PutObject", "s3:GetBucketLocation"], Resource = ["arn:aws:s3:::${var.lake_bucket}", "arn:aws:s3:::${var.lake_bucket}/*"] },
    ]
  })
}

resource "aws_cloudwatch_log_group" "apps" {
  for_each          = toset(["site-api", "insights-api"])
  name              = "/${var.name_prefix}/${each.key}"
  retention_in_days = 3
}

locals {
  jdbc_url = "jdbc:postgresql://${aws_db_instance.this.address}:5432/scats_demo"
  common_env = [
    { name = "DB_URL", value = local.jdbc_url },
    { name = "DB_USER", value = "scats_demo" },
    { name = "OIDC_ISSUER", value = var.oidc.issuer },
    { name = "OIDC_JWK_SET_URI", value = var.oidc.jwk_set_uri },
    { name = "OIDC_SCOPE_PREFIX", value = var.oidc.scope_prefix },
    { name = "SERVER_SERVLET_CONTEXT_PATH", value = "/api" },
    { name = "AWS_REGION", value = data.aws_region.current.region },
    { name = "CORS_ALLOWED_ORIGINS", value = "" },
  ]
  secrets = [{ name = "DB_PASSWORD", valueFrom = aws_ssm_parameter.secrets["db-password"].arn }]
  log = { for k, g in aws_cloudwatch_log_group.apps : k => {
    logDriver = "awslogs"
    options   = { "awslogs-group" = g.name, "awslogs-region" = data.aws_region.current.region, "awslogs-stream-prefix" = k }
  } }
  services = {
    site-api = {
      port     = 8081
      role     = aws_iam_role.site_api.arn
      path     = "/api/*"
      priority = 20
      container = [
        {
          name             = "site-api"
          image            = var.images.site_api
          essential        = true
          portMappings     = [{ containerPort = 8081 }]
          environment      = concat(local.common_env, [{ name = "SERVER_PORT", value = "8081" }, { name = "ARCGIS_LGA_URL", value = "http://localhost:8090/arcgis/rest/services/LGA/FeatureServer/0" }])
          secrets          = local.secrets
          logConfiguration = local.log["site-api"]
        },
        {
          name             = "arcgis-stub"
          image            = var.images.arcgis_stub
          essential        = false
          environment      = [{ name = "PORT", value = "8090" }]
          logConfiguration = local.log["site-api"]
        },
      ]
    }
    insights-api = {
      port     = 8082
      role     = aws_iam_role.insights_api.arn
      path     = "/api/v1/insights/*"
      priority = 10
      container = [{
        name         = "insights-api"
        image        = var.images.insights_api
        essential    = true
        portMappings = [{ containerPort = 8082 }]
        environment = concat(local.common_env, [
          { name = "SERVER_PORT", value = "8082" },
          { name = "QUERY_ENGINE", value = "athena" },
          { name = "ATHENA_WORKGROUP", value = var.athena_workgroup },
          { name = "GLUE_DATABASE", value = var.glue_database },
        ])
        secrets          = local.secrets
        logConfiguration = local.log["insights-api"]
      }]
    }
  }
}

resource "aws_ecs_task_definition" "apps" {
  for_each                 = local.services
  family                   = "${var.name_prefix}-${each.key}"
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = var.task_size.cpu
  memory                   = var.task_size.memory
  execution_role_arn       = aws_iam_role.execution.arn
  task_role_arn            = each.value.role
  container_definitions    = jsonencode(each.value.container)
  runtime_platform {
    operating_system_family = "LINUX"
    cpu_architecture        = "ARM64"
  }
}

# ---------- load balancer ----------
resource "aws_lb" "this" {
  name                       = "${var.name_prefix}-alb"
  load_balancer_type         = "application"
  internal                   = false
  security_groups            = [aws_security_group.alb.id]
  subnets                    = var.public_subnet_ids
  drop_invalid_header_fields = true
}

resource "aws_lb_target_group" "apps" {
  for_each             = local.services
  name                 = "${var.name_prefix}-${each.key}"
  port                 = each.value.port
  protocol             = "HTTP"
  target_type          = "ip"
  vpc_id               = var.vpc_id
  deregistration_delay = 15
  health_check {
    path                = "/api/actuator/health/readiness"
    matcher             = "200"
    interval            = 15
    healthy_threshold   = 2
    unhealthy_threshold = 3
  }
}

resource "aws_lb_listener" "http" {
  load_balancer_arn = aws_lb.this.arn
  port              = 80
  protocol          = "HTTP"
  default_action {
    type = "fixed-response"
    fixed_response {
      content_type = "text/plain"
      message_body = "Forbidden"
      status_code  = "403"
    }
  }
}

resource "aws_lb_listener_rule" "apps" {
  for_each     = local.services
  listener_arn = aws_lb_listener.http.arn
  priority     = each.value.priority
  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.apps[each.key].arn
  }
  condition {
    path_pattern {
      values = [each.value.path]
    }
  }
  condition {
    http_header {
      http_header_name = "X-Origin-Verify"
      values           = [random_password.origin_secret.result]
    }
  }
}

resource "aws_ecs_service" "apps" {
  for_each                          = local.services
  name                              = each.key
  cluster                           = aws_ecs_cluster.this.id
  task_definition                   = aws_ecs_task_definition.apps[each.key].arn
  desired_count                     = var.desired_count
  launch_type                       = "FARGATE"
  health_check_grace_period_seconds = 120
  enable_execute_command            = false
  deployment_circuit_breaker {
    enable   = true
    rollback = true
  }
  network_configuration {
    subnets          = var.public_subnet_ids
    security_groups  = [aws_security_group.tasks.id, aws_security_group.db_clients.id]
    assign_public_ip = true # no NAT gateway (cost); inbound is still ALB-only
  }
  load_balancer {
    target_group_arn = aws_lb_target_group.apps[each.key].arn
    container_name   = each.key
    container_port   = each.value.port
  }
}

resource "aws_ssm_parameter" "outputs" {
  for_each = {
    alb_dns         = aws_lb.this.dns_name
    alb_arn_suffix  = aws_lb.this.arn_suffix
    db_identifier   = aws_db_instance.this.identifier
    db_address      = aws_db_instance.this.address
    db_clients_sg   = aws_security_group.db_clients.id
    cluster_name    = aws_ecs_cluster.this.name
    db_password_arn = aws_ssm_parameter.secrets["db-password"].arn
  }
  name  = "/${var.name_prefix}/apps/${each.key}"
  type  = "String"
  value = each.value
}

output "alb_dns_name" {
  value = aws_lb.this.dns_name
}

output "cluster_name" {
  value = aws_ecs_cluster.this.name
}
