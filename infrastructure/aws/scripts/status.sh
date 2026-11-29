#!/usr/bin/env bash
# Shows the state of the deployment.
#   status.sh            summary (never prints the address in CI)
#   status.sh --url      print only the URL (local use, e.g. make aws-smoke)
#   status.sh --notify   email the current URL to the registered address again
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
require aws

id="$(instance_id)"
mode="${1:-}"

if [[ "$mode" == "--url" ]]; then
  [[ "$IN_CI" != "true" ]] || die "--url is for local use only"
  [[ -n "$id" ]] || die "nothing is deployed"
  ip="$(instance_public_ip "$id")"
  [[ -n "$ip" ]] || die "the instance has no address (is it stopped?)"
  echo "https://$ip"
  exit 0
fi

if [[ -z "$id" ]]; then
  log "Nothing is deployed in $AWS_REGION"
  exit 0
fi

state="$(instance_state "$id")"
log "Deployment in $AWS_REGION"
info "instance:       $state"
info "database:       $(db_status)"
info "desired state:  $(desired_state)"
info "last start:     $(runtime_status)"

if [[ "$mode" == "--notify" ]]; then
  [[ "$state" == "running" ]] || die "the instance is $state; start it first"
  ip="$(instance_public_ip "$id")"
  mask "$ip"
  topic=$(aws ssm get-parameter --name "$PARAM_ROOT/config/sns_topic_arn" --query Parameter.Value --output text)
  user=$(aws ssm get-parameter --name "$PARAM_ROOT/config/app_username" --query Parameter.Value --output text)
  aws sns publish --topic-arn "$topic" --subject "Workflow Platform address" \
    --message "The Workflow Platform is at https://$ip (user name: $user, password: your APP_PASSWORD secret). Status: $(runtime_status)" >/dev/null
  info "address emailed to the registered address"
elif [[ "$state" == "running" ]]; then
  announce_url "$id" | sed 's/(also emailed to the registered address)//'
fi
