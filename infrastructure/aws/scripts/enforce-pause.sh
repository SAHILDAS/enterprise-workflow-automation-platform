#!/usr/bin/env bash
# Run daily by the GitHub workflow. AWS automatically starts a stopped RDS database after
# seven days; if the environment is meant to be paused, stop it again.
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
require aws

if [[ "$(desired_state)" != "paused" ]]; then
  log "Environment is not paused; nothing to do"
  exit 0
fi
case "$(db_status)" in
  available)
    log "Database restarted on its own while paused; stopping it again"
    aws rds stop-db-instance --db-instance-identifier "$DB_ID" >/dev/null
    ;;
  *) log "Database is '$(db_status)'; nothing to do" ;;
esac
id="$(instance_id)"
if [[ -n "$id" && "$(instance_state "$id")" == "running" ]]; then
  log "Instance is running while paused; stopping it"
  aws ec2 stop-instances --instance-ids "$id" >/dev/null
fi
