#!/usr/bin/env bash
# Starts the database, then the instance, and waits for the application. The instance gets a
# new public address and emails it.
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
require aws

id="$(instance_id)"
[[ -n "$id" ]] || die "nothing is deployed; run the 'deploy' action first"
set_desired_state running
since=$(date -u +%s)

log "Starting the database"
case "$(db_status)" in
  stopped) aws rds start-db-instance --db-instance-identifier "$DB_ID" >/dev/null ;;
esac
wait_db available

log "Starting the instance"
case "$(instance_state "$id")" in
  running)
    info "already running; restarting the application so it re-sends the URL"
    aws ssm send-command --instance-ids "$id" --document-name AWS-RunShellScript \
      --parameters 'commands=["systemctl restart --no-block workflow-platform.service"]' >/dev/null
    ;;
  stopping)
    aws ec2 wait instance-stopped --instance-ids "$id"
    aws ec2 start-instances --instance-ids "$id" >/dev/null
    ;;
  *) aws ec2 start-instances --instance-ids "$id" >/dev/null ;;
esac
aws ec2 wait instance-running --instance-ids "$id"

wait_healthy "$since" 1500
log "Running"
announce_url "$id"
