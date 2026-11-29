output "instance_id" {
  value = aws_instance.app.id
}

output "db_identifier" {
  value = aws_db_instance.db.identifier
}

output "sns_topic_arn" {
  value = aws_sns_topic.notifications.arn
}

output "registry" {
  value = local.registry
}

output "log_group" {
  value = aws_cloudwatch_log_group.containers.name
}

# Marked sensitive so it never appears in CI logs; read it with `make aws-status`.
output "public_url" {
  value     = "https://${aws_instance.app.public_ip}"
  sensitive = true
}

output "stats_dead_letter_queue_url" {
  value = aws_sqs_queue.stats_dlq.url
}
