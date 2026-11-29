# Event transport on AWS: SNS topics (one per logical topic) with SQS queues for consumers.
# Replaces Kafka in the free-tier deployment (MESSAGING_BROKER=sns). SNS and SQS each include
# 1 million requests per month in the always-free tier; this application uses a small fraction.

locals {
  event_topics = {
    workflow  = "workflow-lifecycle-events"
    execution = "execution-lifecycle-events"
  }
  # The services derive each topic ARN as prefix + topic name (see MessagingProperties).
  event_topic_arn_prefix = "arn:aws:sns:${var.region}:${local.account_id}:${var.project}-"
}

resource "aws_sns_topic" "events" {
  for_each = local.event_topics
  name     = "${var.project}-${each.value}"
}

# Run statistics consumer (workflow-service) <- execution lifecycle events.
resource "aws_sqs_queue" "stats_dlq" {
  name                      = "${var.project}-workflow-stats-dlq"
  message_retention_seconds = 1209600 # 14 days to inspect failures
  sqs_managed_sse_enabled   = true
}

resource "aws_sqs_queue" "stats" {
  name                       = "${var.project}-workflow-stats"
  visibility_timeout_seconds = 60
  receive_wait_time_seconds  = 20
  message_retention_seconds  = 345600 # 4 days
  sqs_managed_sse_enabled    = true

  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.stats_dlq.arn
    maxReceiveCount     = 5
  })
}

resource "aws_sqs_queue_policy" "stats" {
  queue_url = aws_sqs_queue.stats.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Sid       = "AllowExecutionEventsTopic"
      Effect    = "Allow"
      Principal = { Service = "sns.amazonaws.com" }
      Action    = "sqs:SendMessage"
      Resource  = aws_sqs_queue.stats.arn
      Condition = { ArnEquals = { "aws:SourceArn" = aws_sns_topic.events["execution"].arn } }
    }]
  })
}

resource "aws_sns_topic_subscription" "stats" {
  topic_arn            = aws_sns_topic.events["execution"].arn
  protocol             = "sqs"
  endpoint             = aws_sqs_queue.stats.arn
  raw_message_delivery = true

  depends_on = [aws_sqs_queue_policy.stats]
}
