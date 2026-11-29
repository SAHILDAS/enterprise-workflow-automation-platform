#!/usr/bin/env bash
# One-time AWS setup, run locally with an administrator profile:
#   bootstrap.sh            create the state bucket and the GitHub deploy role
#   bootstrap.sh --destroy  remove them (run the 'destroy' action first)
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
require aws terraform
[[ "$IN_CI" != "true" ]] || die "run the bootstrap locally, not in CI"

dir="$AWS_ROOT/bootstrap"
log "Account $(account_id), region $AWS_REGION"
terraform -chdir="$dir" init -input=false >/dev/null

extra=()
if aws iam list-open-id-connect-providers --query 'OpenIDConnectProviderList[].Arn' --output text \
  | grep -q 'token.actions.githubusercontent.com'; then
  if ! terraform -chdir="$dir" state list 2>/dev/null | grep -q 'aws_iam_openid_connect_provider.github\[0\]'; then
    info "the account already has a GitHub OIDC provider; reusing it"
    extra+=(-var create_oidc_provider=false)
  fi
fi

if [[ "${1:-}" == "--destroy" ]]; then
  [[ -z "$(instance_id)" ]] || die "the application stack still exists; run the destroy action first"
  terraform -chdir="$dir" destroy "${extra[@]}"
  exit 0
fi

terraform -chdir="$dir" apply "${extra[@]}"
terraform -chdir="$dir" output -raw next_steps
