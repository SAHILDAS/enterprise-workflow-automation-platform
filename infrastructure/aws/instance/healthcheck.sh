#!/usr/bin/env bash
# Exit 0 when every container of the stack is running and healthy. Prints a one-line summary.
set -euo pipefail

ids=$(docker ps -q --filter "label=com.docker.compose.project=workflow-platform")
if [[ -z "$ids" ]]; then
  echo "unhealthy: no containers running"
  exit 1
fi

expected=4
running=0
unhealthy=()
for id in $ids; do
  running=$((running + 1))
  name=$(docker inspect -f '{{index .Config.Labels "com.docker.compose.service"}}' "$id")
  health=$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' "$id")
  if [[ "$health" != "healthy" ]]; then
    unhealthy+=("$name=$health")
  fi
done

if (( running < expected )) || (( ${#unhealthy[@]} > 0 )); then
  echo "unhealthy: $running/$expected running ${unhealthy[*]:-}"
  exit 1
fi
echo "healthy: $running/$expected containers"
