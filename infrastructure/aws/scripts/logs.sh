#!/usr/bin/env bash
# Shows recent container logs from CloudWatch (local use).
#   logs.sh            last 30 minutes
#   SINCE=2h logs.sh   last 2 hours
#   logs.sh --follow   stream
source "$(dirname "${BASH_SOURCE[0]}")/lib.sh"
require aws
[[ "$IN_CI" != "true" ]] || die "logs are not shown in CI because the repository's Actions logs are public"
aws logs tail "/$PROJECT/containers" --since "${SINCE:-30m}" --format short "$@"
