#!/usr/bin/env bash
# Deletes every resource of the application stack: instance, database (no final snapshot by
# default), registries and images, logs, parameters, notification topic, budget.
# What remains is the free bootstrap (state bucket + GitHub deploy role); remove it locally
# with `make aws-bootstrap-destroy` if you want nothing left at all.
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
require aws terraform jq

if [[ "${CONFIRM:-}" != "destroy" ]]; then
  if [[ -t 0 && "$IN_CI" != "true" ]]; then
    read -r -p "This permanently deletes the deployment and its database. Type 'destroy' to continue: " CONFIRM
  fi
  [[ "${CONFIRM:-}" == "destroy" ]] || die "not confirmed (set CONFIRM=destroy)"
fi

log "Terraform init"
tf_init
tf_vars
# Destroy does not need real values for these.
export TF_VAR_app_password="${TF_VAR_app_password:-unused}"

log "Destroying the stack (the database deletion takes a few minutes)"
tf destroy -auto-approve

log "Removing deployment artifacts and runtime parameters"
aws s3 rm "s3://$(state_bucket)/artifacts/" --recursive --only-show-errors || true
mapfile -t params < <(aws ssm get-parameters-by-path --path "$PARAM_ROOT" --recursive \
  --query 'Parameters[].Name' --output json | jq -r '.[]')
if ((${#params[@]} > 0)); then
  aws ssm delete-parameters --names "${params[@]}" >/dev/null
fi

log "Destroyed. Remaining (free): state bucket $(state_bucket) and the GitHub deploy role."
