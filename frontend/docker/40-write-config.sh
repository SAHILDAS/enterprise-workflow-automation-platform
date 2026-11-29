#!/bin/sh
# Writes the browser runtime config from environment variables at container start,
# so the same image works for every environment.
set -eu
escape() { printf '%s' "$1" | sed 's/\\/\\\\/g; s/"/\\"/g'; }
cat > /usr/share/nginx/html/config.js <<CONFIG
window.__APP_CONFIG__ = {
  authEnabled: $( [ "${AUTH_ENABLED:-false}" = "true" ] && echo true || echo false ),
  oidcAuthority: "$(escape "${OIDC_AUTHORITY:-}")",
  oidcClientId: "$(escape "${OIDC_CLIENT_ID:-}")",
  oidcScope: "$(escape "${OIDC_SCOPE:-openid profile}")"
};
CONFIG
echo "Wrote runtime config (authEnabled=${AUTH_ENABLED:-false})"
