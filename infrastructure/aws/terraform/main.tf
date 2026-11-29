# Free-tier topology (ap-south-1):
#
#   Internet --443/80 (allowed_cidrs only)--> EC2 t3.micro [edge nginx (TLS + password) -> ui -> services]
#                                                  |
#                                                  +--5432--> RDS PostgreSQL db.t3.micro (private)
#
# Default VPC, no NAT gateway, no load balancer, no Elastic IP: nothing here bills while stopped
# except storage. Kafka is not deployed; events stay in the outbox table (KAFKA_ENABLED=false).

data "aws_caller_identity" "current" {}

data "aws_vpc" "default" {
  default = true
}

data "aws_subnets" "default" {
  filter {
    name   = "vpc-id"
    values = [data.aws_vpc.default.id]
  }
  filter {
    name   = "default-for-az"
    values = ["true"]
  }
}

locals {
  name       = var.project
  account_id = data.aws_caller_identity.current.account_id
  registry   = "${local.account_id}.dkr.ecr.${var.region}.amazonaws.com"
  subnet_ids = sort(data.aws_subnets.default.ids)
  param_root = "/${var.project}"
  services   = ["workflow-service", "execution-service", "workflow-ui"]
}

# ---------------------------------------------------------------------------
# Network access
# ---------------------------------------------------------------------------
resource "aws_security_group" "app" {
  name        = "${local.name}-app"
  description = "Workflow platform instance: HTTPS/HTTP from allowed networks only"
  vpc_id      = data.aws_vpc.default.id
}

resource "aws_vpc_security_group_ingress_rule" "https" {
  count             = length(var.allowed_cidrs)
  security_group_id = aws_security_group.app.id
  description       = "HTTPS"
  cidr_ipv4         = var.allowed_cidrs[count.index]
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443
}

resource "aws_vpc_security_group_ingress_rule" "http" {
  count             = length(var.allowed_cidrs)
  security_group_id = aws_security_group.app.id
  description       = "HTTP (redirects to HTTPS)"
  cidr_ipv4         = var.allowed_cidrs[count.index]
  ip_protocol       = "tcp"
  from_port         = 80
  to_port           = 80
}

resource "aws_vpc_security_group_egress_rule" "app_all" {
  security_group_id = aws_security_group.app.id
  description       = "Outbound: package/image downloads, AWS APIs, HTTP steps"
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "-1"
}

# ---------------------------------------------------------------------------
# Container registry (images are built and pushed by the deploy script)
# ---------------------------------------------------------------------------
resource "aws_ecr_repository" "service" {
  for_each             = toset(local.services)
  name                 = "${var.project}/${each.key}"
  image_tag_mutability = "IMMUTABLE"
  force_delete         = true

  image_scanning_configuration {
    scan_on_push = true
  }
}

# Keep only the newest image per repository: stays within the 500 MB free storage.
resource "aws_ecr_lifecycle_policy" "service" {
  for_each   = aws_ecr_repository.service
  repository = each.value.name
  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "Keep only the latest image"
      selection = {
        tagStatus   = "any"
        countType   = "imageCountMoreThan"
        countNumber = 1
      }
      action = { type = "expire" }
    }]
  })
}

# ---------------------------------------------------------------------------
# Notifications, logs, cost guard
# ---------------------------------------------------------------------------
resource "aws_sns_topic" "notifications" {
  name = "${local.name}-notifications"
}

# AWS emails a confirmation link once; nothing is delivered until it is clicked.
resource "aws_sns_topic_subscription" "email" {
  count     = nonsensitive(var.notify_email != "") ? 1 : 0
  topic_arn = aws_sns_topic.notifications.arn
  protocol  = "email"
  endpoint  = var.notify_email
}

resource "aws_cloudwatch_log_group" "containers" {
  name              = "/${var.project}/containers"
  retention_in_days = 3
}

resource "aws_budgets_budget" "monthly" {
  count        = nonsensitive(var.notify_email != "") ? 1 : 0
  name         = "${local.name}-monthly"
  budget_type  = "COST"
  limit_amount = tostring(var.monthly_budget_usd)
  limit_unit   = "USD"
  time_unit    = "MONTHLY"

  notification {
    comparison_operator        = "GREATER_THAN"
    threshold                  = 100
    threshold_type             = "PERCENTAGE"
    notification_type          = "ACTUAL"
    subscriber_email_addresses = [var.notify_email]
  }

  notification {
    comparison_operator        = "GREATER_THAN"
    threshold                  = 100
    threshold_type             = "PERCENTAGE"
    notification_type          = "FORECASTED"
    subscriber_email_addresses = [var.notify_email]
  }
}
