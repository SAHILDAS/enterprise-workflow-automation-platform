#!/usr/bin/env bash
# End-to-end smoke test through the public entry point (the UI's nginx proxy).
#
#   scripts/smoke-test.sh                      # local stack: http://localhost:8080
#   scripts/smoke-test.sh http://1.2.3.4       # e.g. the AWS deployment
#   TOKEN=eyJ... scripts/smoke-test.sh URL     # when SECURITY_ENABLED=true
#
# Creates a workflow (CONDITION -> APPROVAL -> NOTIFICATION), publishes and activates it,
# starts a run, approves it and waits for COMPLETED. Also checks that internal and metrics
# endpoints are not exposed publicly. Needs curl and jq.
set -euo pipefail

BASE_URL="${1:-http://localhost:8080}"
BASE_URL="${BASE_URL%/}"
WF="$BASE_URL/workflow-api/api/v1"
EX="$BASE_URL/execution-api/api/v1"
AUTH=()
if [[ -n "${TOKEN:-}" ]]; then
  AUTH+=(-H "Authorization: Bearer ${TOKEN}")
fi
# AWS: password prompt in front of the site (INSECURE=1 accepts its self-signed certificate)
if [[ -n "${BASIC_AUTH:-}" ]]; then
  AUTH+=(-u "$BASIC_AUTH")
fi
if [[ "${INSECURE:-0}" == "1" ]]; then
  AUTH+=(-k)
fi

pass() { printf '  \033[32m✔\033[0m %s\n' "$1"; }
fail() { printf '  \033[31m✘ %s\033[0m\n' "$1" >&2; exit 1; }

# call METHOD URL [JSON_BODY] -> prints body; fails on HTTP >= 400
call() {
  local method="$1" url="$2" body="${3:-}" response status
  if [[ -n "$body" ]]; then
    response=$(curl -sS -X "$method" "${AUTH[@]}" -H 'Content-Type: application/json' -d "$body" -w $'\n%{http_code}' "$url")
  else
    response=$(curl -sS -X "$method" "${AUTH[@]}" -w $'\n%{http_code}' "$url")
  fi
  status="${response##*$'\n'}"
  body="${response%$'\n'*}"
  if (( status >= 400 )); then
    echo "$body" >&2
    fail "$method $url returned HTTP $status"
  fi
  printf '%s' "$body"
}

status_of() { curl -s -o /dev/null -w '%{http_code}' "${AUTH[@]}" "$1"; }

echo "Smoke testing $BASE_URL"

[[ "$(status_of "$BASE_URL/healthz")" == 200 ]] || fail "UI is not healthy"
pass "UI is up"
[[ "$(curl -s "${AUTH[@]}" "$BASE_URL/workflow-api/actuator/health" | jq -r .status)" == UP ]] || fail "workflow-service not UP"
[[ "$(curl -s "${AUTH[@]}" "$BASE_URL/execution-api/actuator/health" | jq -r .status)" == UP ]] || fail "execution-service not UP"
pass "both services report UP"

[[ "$(status_of "$BASE_URL/workflow-api/internal/v1/workflows/00000000-0000-0000-0000-000000000000/snapshot")" == 404 ]] \
  || fail "internal API is reachable from outside"
[[ "$(status_of "$BASE_URL/execution-api/actuator/prometheus")" == 404 ]] || fail "metrics are reachable from outside"
pass "internal API and metrics are not publicly exposed"

name="Smoke test $(date +%Y%m%d-%H%M%S)-$RANDOM"
workflow_id=$(call POST "$WF/workflows" "{\"name\": \"$name\", \"description\": \"Created by scripts/smoke-test.sh\"}" | jq -r .id)
pass "created workflow $workflow_id"

definition='{
  "changeNote": "smoke test",
  "steps": [
    {"key": "check", "name": "Big order?", "type": "CONDITION",
     "branches": [{"when": "input.amount > 1000", "next": "approve"}], "next": "notify"},
    {"key": "approve", "name": "Manager approval", "type": "APPROVAL",
     "config": {"instructions": "Smoke test approval"}, "next": "notify"},
    {"key": "notify", "name": "Log result", "type": "NOTIFICATION",
     "config": {"channel": "LOG", "message": "Order {{input.orderId}} done"}}
  ]
}'
call PUT "$WF/workflows/$workflow_id/versions/1/definition" "$definition" > /dev/null
[[ "$(call POST "$WF/workflows/$workflow_id/versions/1/validate" | jq -r .valid)" == true ]] || fail "definition is invalid"
call POST "$WF/workflows/$workflow_id/versions/1/publish" '{"activate": true}' > /dev/null
pass "defined, validated, published and activated v1"

execution_id=$(curl -sS "${AUTH[@]}" -H 'Content-Type: application/json' -H "Idempotency-Key: $(cat /proc/sys/kernel/random/uuid 2>/dev/null || date +%s%N)" \
  -d "{\"workflowId\": \"$workflow_id\", \"input\": {\"orderId\": 42, \"amount\": 5000}}" "$EX/executions" | jq -r .id)
[[ "$execution_id" != null && -n "$execution_id" ]] || fail "could not start a run"
pass "started run $execution_id"

wait_for() {
  local expected="$1" status=""
  for _ in $(seq 1 60); do
    status=$(call GET "$EX/executions/$execution_id" | jq -r .execution.status)
    [[ "$status" == "$expected" ]] && return 0
    sleep 1
  done
  fail "run is $status, expected $expected"
}

wait_for WAITING
pass "run is waiting for approval"
call POST "$EX/executions/$execution_id/steps/approve/approve" '{"comment": "approved by smoke test"}' > /dev/null
wait_for COMPLETED
output=$(call GET "$EX/executions/$execution_id" | jq -r .execution.output.message)
[[ "$output" == "Order 42 done" ]] || fail "unexpected output: $output"
pass "approved; run COMPLETED with output \"$output\""

timeline=$(call GET "$EX/executions/$execution_id/timeline" | jq -r '[.[].type] | join(", ")')
pass "timeline: $timeline"

call POST "$WF/workflows/$workflow_id/deactivate" > /dev/null
pass "deactivated the smoke-test workflow"
echo "All checks passed."
