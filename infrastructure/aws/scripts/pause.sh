#!/usr/bin/env bash
# Stops the instance and the database. Nothing is deleted; only storage is billed while paused
# (within the free tier allowances). Note: AWS restarts a stopped RDS database after 7 days;
# the scheduled GitHub workflow stops it again (enforce-pause.sh).
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
require aws

id="$(instance_id)"
[[ -n "$id" ]] || die "nothing is deployed"
set_desired_state paused

log "Stopping the instance"
if [[ "$(instance_state "$id")" != "stopped" ]]; then
  aws ec2 stop-instances --instance-ids "$id" >/dev/null
  aws ec2 wait instance-stopped --instance-ids "$id"
fi
info "instance stopped"

log "Stopping the database"
case "$(db_status)" in
  available)
    aws rds stop-db-instance --db-instance-identifier "$DB_ID" >/dev/null
    wait_db stopped
    ;;
  stopped) ;;
  *) info "database is '$(db_status)'; it will be stopped by the next scheduled check" ;;
esac
info "database stopped"
log "Paused. Start again with the 'start' action (or make aws-resume)."
