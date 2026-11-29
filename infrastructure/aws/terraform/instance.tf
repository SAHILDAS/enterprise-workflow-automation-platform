data "aws_ssm_parameter" "al2023" {
  name = "/aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-x86_64"
}

# ---------------------------------------------------------------------------
# Runtime configuration read by the instance at every start (see instance/start.sh)
# ---------------------------------------------------------------------------
locals {
  string_params = {
    "registry"      = local.registry
    "image_tag"     = var.image_tag
    "db_url"        = "jdbc:postgresql://${aws_db_instance.db.address}:${aws_db_instance.db.port}/${aws_db_instance.db.db_name}?sslmode=require"
    "db_username"   = aws_db_instance.db.username
    "app_username"  = var.app_username
    "log_group"     = aws_cloudwatch_log_group.containers.name
    "sns_topic_arn" = aws_sns_topic.notifications.arn
    # Event transport (messaging.tf)
    "event_topic_arn_prefix" = local.event_topic_arn_prefix
    "stats_queue_url"        = aws_sqs_queue.stats.url
  }
}

resource "aws_ssm_parameter" "config" {
  for_each = local.string_params
  name     = "${local.param_root}/config/${each.key}"
  type     = "String"
  value    = each.value
}

resource "aws_ssm_parameter" "db_password" {
  name  = "${local.param_root}/config/db_password"
  type  = "SecureString"
  value = random_password.db.result
}

resource "aws_ssm_parameter" "app_password" {
  name  = "${local.param_root}/config/app_password"
  type  = "SecureString"
  value = var.app_password
}

# ---------------------------------------------------------------------------
# Instance identity: pull images, read config, write logs, send the URL email, SSM access
# ---------------------------------------------------------------------------
resource "aws_iam_role" "instance" {
  name = "${local.name}-instance"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "ec2.amazonaws.com" }
      Action    = "sts:AssumeRole"
    }]
  })
}

resource "aws_iam_role_policy_attachment" "ssm_core" {
  role       = aws_iam_role.instance.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
}

resource "aws_iam_role_policy" "instance" {
  name = "runtime"
  role = aws_iam_role.instance.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = ["ecr:GetAuthorizationToken"]
        Resource = "*"
      },
      {
        Effect   = "Allow"
        Action   = ["ecr:BatchGetImage", "ecr:GetDownloadUrlForLayer", "ecr:BatchCheckLayerAvailability"]
        Resource = [for r in aws_ecr_repository.service : r.arn]
      },
      {
        Effect   = "Allow"
        Action   = ["ssm:GetParameter", "ssm:GetParameters", "ssm:GetParametersByPath"]
        Resource = "arn:aws:ssm:${var.region}:${local.account_id}:parameter${local.param_root}/*"
      },
      {
        Effect   = "Allow"
        Action   = ["ssm:PutParameter"]
        Resource = "arn:aws:ssm:${var.region}:${local.account_id}:parameter${local.param_root}/runtime/*"
      },
      {
        Effect   = "Allow"
        Action   = ["s3:ListBucket"]
        Resource = "arn:aws:s3:::${var.artifacts_bucket}"
        Condition = {
          StringLike = { "s3:prefix" = ["artifacts/*", "artifacts"] }
        }
      },
      {
        Effect   = "Allow"
        Action   = ["s3:GetObject"]
        Resource = "arn:aws:s3:::${var.artifacts_bucket}/artifacts/*"
      },
      {
        Effect   = "Allow"
        Action   = ["logs:CreateLogStream", "logs:PutLogEvents", "logs:DescribeLogStreams"]
        Resource = "${aws_cloudwatch_log_group.containers.arn}:*"
      },
      {
        Effect   = "Allow"
        Action   = ["sns:Publish"]
        Resource = concat([aws_sns_topic.notifications.arn], [for t in aws_sns_topic.events : t.arn])
      },
      {
        Effect   = "Allow"
        Action   = ["sqs:ReceiveMessage", "sqs:DeleteMessage", "sqs:ChangeMessageVisibility", "sqs:GetQueueAttributes"]
        Resource = aws_sqs_queue.stats.arn
      },
    ]
  })
}

resource "aws_iam_instance_profile" "instance" {
  name = "${local.name}-instance"
  role = aws_iam_role.instance.name
}

data "cloudinit_config" "instance" {
  gzip          = true
  base64_encode = true

  part {
    content_type = "text/x-shellscript"
    content = templatefile("${path.module}/bootstrap.sh.tftpl", {
      region          = var.region
      artifacts_uri   = "s3://${var.artifacts_bucket}/artifacts/"
      param_root      = local.param_root
      compose_version = var.docker_compose_version
    })
  }
}

resource "aws_instance" "app" {
  ami                         = data.aws_ssm_parameter.al2023.value
  instance_type               = var.instance_type
  subnet_id                   = local.subnet_ids[0]
  vpc_security_group_ids      = [aws_security_group.app.id]
  iam_instance_profile        = aws_iam_instance_profile.instance.name
  associate_public_ip_address = true
  user_data_base64            = data.cloudinit_config.instance.rendered
  user_data_replace_on_change = true

  # Never burst into paid CPU credits.
  credit_specification {
    cpu_credits = "standard"
  }

  # IMDSv2 only. Hop limit 2 lets the service containers use the instance role for SNS/SQS;
  # workflow HTTP steps still cannot reach the metadata endpoint (EgressGuard blocks link-local).
  metadata_options {
    http_tokens                 = "required"
    http_put_response_hop_limit = 2
    http_endpoint               = "enabled"
  }

  root_block_device {
    volume_type           = "gp3"
    volume_size           = 16
    encrypted             = true
    delete_on_termination = true
  }

  tags = {
    Name = "${local.name}-app"
  }

  lifecycle {
    # A newer Amazon Linux image must not replace a running instance on every deploy.
    ignore_changes = [ami]
  }

  depends_on = [aws_ssm_parameter.config, aws_ssm_parameter.db_password, aws_ssm_parameter.app_password]
}
