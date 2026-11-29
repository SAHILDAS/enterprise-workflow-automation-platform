#!/usr/bin/env bash
# Creates the stack on first run, updates it afterwards. Idempotent.
#   1. starts paused resources, 2. creates the image repositories, 3. builds and pushes
#   the images, 4. uploads the instance files, 5. applies Terraform, 6. (re)starts the
#   application and waits for it to report healthy. The instance emails the URL.
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
require aws terraform docker jq git

[[ -n "${APP_PASSWORD:-}" ]] || die "APP_PASSWORD is not set (GitHub secret APP_PASSWORD)"
((${#APP_PASSWORD} >= 12)) || die "APP_PASSWORD must be at least 12 characters"
if [[ -z "${NOTIFY_EMAIL:-}" ]]; then
  [[ "$IN_CI" == "true" ]] && die "NOTIFY_EMAIL is not set (GitHub secret NOTIFY_EMAIL)"
  echo "warning: NOTIFY_EMAIL is not set; no URL email or cost alerts will be sent"
fi
mask "$APP_PASSWORD"
mask "${NOTIFY_EMAIL:-}"

since=$(date -u +%s)

log "Terraform init (region $AWS_REGION)"
tf_init
tf_vars

existing="$(instance_id)"
if [[ -n "$existing" ]]; then
  log "Existing deployment found"
  if [[ "$(db_status)" == "stopped" ]]; then
    info "starting the paused database"
    aws rds start-db-instance --db-instance-identifier "$DB_ID" >/dev/null
  fi
  if [[ "$(instance_state "$existing")" == "stopped" ]]; then
    info "starting the paused instance"
    aws ec2 start-instances --instance-ids "$existing" >/dev/null
  fi
  [[ "$(db_status)" == "available" ]] || wait_db available
fi
set_desired_state running

log "Container registries"
tf apply -auto-approve -target='aws_ecr_repository.service' -target='aws_ecr_lifecycle_policy.service'

if [[ -z "${IMAGE_TAG:-}" ]]; then
  IMAGE_TAG="$(git -C "$REPO_ROOT" rev-parse --short=12 HEAD)"
  if [[ -n "$(git -C "$REPO_ROOT" status --porcelain)" ]]; then
    IMAGE_TAG="$IMAGE_TAG-dirty-$(date -u +%Y%m%d%H%M%S)"
  fi
fi
registry="$(account_id).dkr.ecr.$AWS_REGION.amazonaws.com"
export TF_VAR_image_tag="$IMAGE_TAG"

log "Images ($IMAGE_TAG)"
aws ecr get-login-password | docker login --username AWS --password-stdin "$registry" >/dev/null
build() {
  local name="$1" context="$2" dockerfile="$3" repo="$PROJECT/$1"
  if aws ecr describe-images --repository-name "$repo" --image-ids "imageTag=$IMAGE_TAG" >/dev/null 2>&1; then
    info "$name:$IMAGE_TAG already in the registry"
    return
  fi
  info "building $name"
  # shellcheck disable=SC2086 # BUILD_CACHE_ARGS is intentionally word-split
  docker buildx build --platform linux/amd64 --provenance=false --push \
    ${BUILD_CACHE_ARGS:-} \
    -t "$registry/$repo:$IMAGE_TAG" -f "$dockerfile" "$context" 2>&1 | redact | grep -E '^(ERROR|#[0-9]+ ERROR)|naming to|pushing' || true
  aws ecr describe-images --repository-name "$repo" --image-ids "imageTag=$IMAGE_TAG" >/dev/null 2>&1 \
    || die "building or pushing $name failed"
}
build workflow-service "$REPO_ROOT" "$REPO_ROOT/services/workflow-service/Dockerfile"
build execution-service "$REPO_ROOT" "$REPO_ROOT/services/execution-service/Dockerfile"
build workflow-ui "$REPO_ROOT/frontend" "$REPO_ROOT/frontend/Dockerfile"

log "Instance files"
aws s3 sync "$AWS_ROOT/instance/" "s3://$(state_bucket)/artifacts/" --delete --only-show-errors

log "Infrastructure"
tf apply -auto-approve

id="$(instance_id)"
[[ -n "$id" ]] || die "no instance after terraform apply"
launched=$(date -u -d "$(aws ec2 describe-instances --instance-ids "$id" --query 'Reservations[0].Instances[0].LaunchTime' --output text)" +%s)

if ((launched >= since)); then
  log "New instance: it installs Docker and starts the application on first boot (about 10 minutes)"
else
  log "Restarting the application with version $IMAGE_TAG"
  aws ec2 wait instance-running --instance-ids "$id"
  for _ in $(seq 1 30); do
    online=$(aws ssm describe-instance-information --filters "Key=InstanceIds,Values=$id" \
      --query 'InstanceInformationList[0].PingStatus' --output text 2>/dev/null || true)
    [[ "$online" == "Online" ]] && break
    info "waiting for the SSM agent"
    sleep 10
  done
  aws ssm send-command --instance-ids "$id" --document-name AWS-RunShellScript \
    --comment "deploy $IMAGE_TAG" \
    --parameters 'commands=["systemctl restart --no-block workflow-platform.service"]' >/dev/null
fi

wait_healthy "$since" 1800
log "Deployed $IMAGE_TAG"
announce_url "$id"
