#!/usr/bin/env bash
# Runs on the instance at every boot and on every redeploy (systemd: workflow-platform.service).
#  1. reads configuration and secrets from SSM Parameter Store
#  2. creates a TLS certificate for the current public IP and the password file
#  3. pulls the images for the configured tag and starts the stack
#  4. waits until every container is healthy, records the result in SSM and
#     emails the URL (or the failure) through SNS
set -euo pipefail

: "${AWS_REGION:?}" "${PARAM_ROOT:?}"
APP_DIR=/opt/workflow-platform/app
RUN_DIR=/opt/workflow-platform/run
COMPOSE=(docker compose -f "$APP_DIR/docker-compose.yml" --env-file "$RUN_DIR/.env" --project-directory "$RUN_DIR")
mkdir -p "$RUN_DIR"
cd "$RUN_DIR"

param() {
  aws ssm get-parameter --name "$PARAM_ROOT/config/$1" --with-decryption --query Parameter.Value --output text
}

imds_token=$(curl -sf -X PUT http://169.254.169.254/latest/api/token -H 'X-aws-ec2-metadata-token-ttl-seconds: 300')
metadata() {
  curl -sf -H "X-aws-ec2-metadata-token: $imds_token" "http://169.254.169.254/latest/meta-data/$1" || true
}
PUBLIC_IP=$(metadata public-ipv4)
INSTANCE_ID=$(metadata instance-id)

REGISTRY=$(param registry)
IMAGE_TAG=$(param image_tag)
APP_USERNAME=$(param app_username)
APP_PASSWORD=$(param app_password)
SNS_TOPIC_ARN=$(param sns_topic_arn)

umask 077
cat > .env <<ENV
AWS_REGION=$AWS_REGION
LOG_GROUP=$(param log_group)
REGISTRY=$REGISTRY
IMAGE_TAG=$IMAGE_TAG
DATABASE_URL=$(param db_url)
DATABASE_USERNAME=$(param db_username)
DATABASE_PASSWORD=$(param db_password)
SNS_TOPIC_ARN_PREFIX=$(param event_topic_arn_prefix)
SQS_STATS_QUEUE_URL=$(param stats_queue_url)
ENV

# Self-signed certificate for this boot's address (the IP changes after stop/start).
san="IP:127.0.0.1"
[[ -n "$PUBLIC_IP" ]] && san="IP:$PUBLIC_IP,$san"
openssl req -x509 -newkey rsa:2048 -nodes -days 397 -keyout tls.key -out tls.crt \
  -subj "/CN=workflow-platform" -addext "subjectAltName=$san" 2>/dev/null
printf '%s:%s\n' "$APP_USERNAME" "$(openssl passwd -apr1 "$APP_PASSWORD")" > htpasswd
chmod 644 tls.crt htpasswd

aws ecr get-login-password | docker login --username AWS --password-stdin "$REGISTRY" >/dev/null
"${COMPOSE[@]}" pull --quiet
"${COMPOSE[@]}" up -d --remove-orphans
docker image prune -af --filter "until=24h" >/dev/null || true

status="unhealthy"
for _ in $(seq 1 120); do
  if bash "$APP_DIR/healthcheck.sh" >/dev/null 2>&1; then
    status="healthy"
    break
  fi
  sleep 10
done

now=$(date -u +%Y-%m-%dT%H:%M:%SZ)
aws ssm put-parameter --name "$PARAM_ROOT/runtime/status" --type String --overwrite \
  --value "$status $IMAGE_TAG $now" >/dev/null

if [[ "$status" == "healthy" ]]; then
  subject="Workflow Platform is running"
  message=$(cat <<MSG
Your Workflow Platform deployment is up.

  URL:       https://$PUBLIC_IP
  User name: $APP_USERNAME
  Password:  the APP_PASSWORD secret you set in GitHub

The certificate is self-signed, so your browser will show a warning the first time; continue
to the site to accept it. The address changes every time the environment is stopped and
started, and you will get a new email each time.

Version:  $IMAGE_TAG
Instance: $INSTANCE_ID ($AWS_REGION)
Time:     $now
MSG
)
else
  subject="Workflow Platform failed to start"
  message=$(cat <<MSG
The Workflow Platform containers did not become healthy within 20 minutes.

Version:  $IMAGE_TAG
Instance: $INSTANCE_ID ($AWS_REGION)
Time:     $now

Check the logs with "make aws-logs", or in CloudWatch Logs under /workflow-platform/containers.
MSG
)
fi
aws sns publish --topic-arn "$SNS_TOPIC_ARN" --subject "$subject" --message "$message" >/dev/null \
  || echo "Could not send the notification email"

echo "Workflow Platform $status ($IMAGE_TAG)"
[[ "$status" == "healthy" ]]
