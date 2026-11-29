#!/usr/bin/env bash
# Shared helpers for the AWS lifecycle scripts. Used both from GitHub Actions and locally.
#
# Inputs (environment):
#   NOTIFY_EMAIL     where the URL and cost alerts are emailed (required for deploy)
#   APP_PASSWORD     password for the site, 12+ characters (required for deploy)
#   ALLOWED_CIDRS    optional comma-separated CIDRs allowed in; default 0.0.0.0/0; "none" = no inbound
#   TF_STATE_BUCKET  optional; default workflow-platform-tfstate-<account id> (made by bootstrap)
#   IMAGE_TAG        optional; default the current git commit
# Locally these can live in infrastructure/aws/aws.env (git-ignored).
set -euo pipefail

AWS_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck disable=SC2034 # used by the scripts that source this file
REPO_ROOT="$(cd "$AWS_ROOT/../.." && pwd)"
TF_DIR="$AWS_ROOT/terraform"
PROJECT="workflow-platform"
PARAM_ROOT="/$PROJECT"
DB_ID="$PROJECT-db"
IN_CI="${GITHUB_ACTIONS:-false}"

if [[ -f "$AWS_ROOT/aws.env" ]]; then
  # shellcheck disable=SC1091
  source "$AWS_ROOT/aws.env"
fi

export AWS_REGION="${AWS_REGION:-ap-south-1}"
export AWS_DEFAULT_REGION="$AWS_REGION"
export AWS_PAGER=""
export TF_IN_AUTOMATION=1
export TF_INPUT=0

log() { printf '\n\033[1m==> %s\033[0m\n' "$*"; }
info() { printf '    %s\n' "$*"; }
die() {
  printf '\033[31mERROR: %s\033[0m\n' "$*" >&2
  exit 1
}

require() {
  local missing=()
  for tool in "$@"; do
    command -v "$tool" >/dev/null 2>&1 || missing+=("$tool")
  done
  ((${#missing[@]} == 0)) || die "missing tools: ${missing[*]} (see docs/deployment/aws-free-tier.md)"
}

# Never let an address reach the (public) GitHub Actions log.
mask() {
  if [[ "$IN_CI" == "true" && -n "${1:-}" ]]; then
    echo "::add-mask::$1"
  fi
}

redact() {
  if [[ "$IN_CI" == "true" ]]; then
    sed -uE 's/([0-9]{1,3}\.){3}[0-9]{1,3}/<redacted-ip>/g; s/ec2-[0-9]+-[0-9]+-[0-9]+-[0-9]+/ec2-<redacted>/g'
  else
    cat
  fi
}

account_id() { aws sts get-caller-identity --query Account --output text; }

state_bucket() { echo "${TF_STATE_BUCKET:-$PROJECT-tfstate-$(account_id)}"; }

tf() { terraform -chdir="$TF_DIR" "$@" 2>&1 | redact; }

tf_init() {
  local bucket
  bucket="$(state_bucket)"
  aws s3api head-bucket --bucket "$bucket" >/dev/null 2>&1 \
    || die "state bucket $bucket not found; run the one-time bootstrap first (make aws-bootstrap)"
  export TF_VAR_artifacts_bucket="$bucket"
  export TF_VAR_region="$AWS_REGION"
  local output
  if ! output=$(terraform -chdir="$TF_DIR" init -input=false -reconfigure \
    -backend-config="bucket=$bucket" \
    -backend-config="key=$PROJECT/terraform.tfstate" \
    -backend-config="region=$AWS_REGION" \
    -backend-config="encrypt=true" \
    -backend-config="use_lockfile=true" 2>&1); then
    printf '%s\n' "$output" | redact
    die "terraform init failed"
  fi
}

# Maps the friendly inputs to Terraform variables.
tf_vars() {
  [[ -n "${NOTIFY_EMAIL:-}" ]] && export TF_VAR_notify_email="$NOTIFY_EMAIL"
  [[ -n "${APP_PASSWORD:-}" ]] && export TF_VAR_app_password="$APP_PASSWORD"
  if [[ -n "${ALLOWED_CIDRS:-}" ]]; then
    if [[ "$ALLOWED_CIDRS" == "none" ]]; then
      export TF_VAR_allowed_cidrs='[]'
    else
      TF_VAR_allowed_cidrs="$(jq -cn --arg v "$ALLOWED_CIDRS" '$v | split(",") | map(gsub("\\s"; "")) | map(select(length > 0))')"
      export TF_VAR_allowed_cidrs
    fi
  fi
}

instance_id() {
  aws ec2 describe-instances \
    --filters "Name=tag:Name,Values=$PROJECT-app" "Name=instance-state-name,Values=pending,running,stopping,stopped" \
    --query 'Reservations[].Instances[].InstanceId | [0]' --output text 2>/dev/null | sed 's/^None$//'
}

instance_state() {
  aws ec2 describe-instances --instance-ids "$1" --query 'Reservations[0].Instances[0].State.Name' --output text
}

instance_public_ip() {
  aws ec2 describe-instances --instance-ids "$1" --query 'Reservations[0].Instances[0].PublicIpAddress' --output text \
    | sed 's/^None$//'
}

db_status() {
  aws rds describe-db-instances --db-instance-identifier "$DB_ID" \
    --query 'DBInstances[0].DBInstanceStatus' --output text 2>/dev/null || true
}

wait_db() {
  local wanted="$1" timeout="${2:-1500}" waited=0 status
  while true; do
    status="$(db_status)"
    [[ "$status" == "$wanted" ]] && return 0
    ((waited >= timeout)) && die "database is '$status', expected '$wanted' after ${timeout}s"
    info "database: $status (waiting for $wanted)"
    sleep 30
    waited=$((waited + 30))
  done
}

set_desired_state() {
  aws ssm put-parameter --name "$PARAM_ROOT/runtime/desired_state" --type String --overwrite --value "$1" >/dev/null
}

desired_state() {
  aws ssm get-parameter --name "$PARAM_ROOT/runtime/desired_state" --query Parameter.Value --output text 2>/dev/null || echo "unknown"
}

runtime_status() {
  aws ssm get-parameter --name "$PARAM_ROOT/runtime/status" --query Parameter.Value --output text 2>/dev/null || echo "none"
}

# Waits until the instance reports a start result newer than $1 (epoch seconds).
wait_healthy() {
  local since="$1" timeout="${2:-1500}" waited=0 status state at
  while ((waited < timeout)); do
    status="$(runtime_status)"
    read -r state _ at <<<"$status"
    if [[ -n "${at:-}" ]] && (($(date -u -d "$at" +%s) >= since)); then
      [[ "$state" == "healthy" ]] && return 0
      die "the instance reported '$state'; check the logs (make aws-logs, or CloudWatch /$PROJECT/containers)"
    fi
    info "waiting for the application to start ($((waited / 60)) min)"
    sleep 30
    waited=$((waited + 30))
  done
  die "no start report from the instance after $((timeout / 60)) minutes"
}

announce_url() {
  local id="$1" ip
  ip="$(instance_public_ip "$id")"
  mask "$ip"
  if [[ "$IN_CI" == "true" ]]; then
    info "The address was emailed to the registered NOTIFY_EMAIL address (it is never printed here)."
  else
    info "URL: https://$ip   (also emailed to the registered address)"
  fi
}
