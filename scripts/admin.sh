#!/usr/bin/env bash
# Usage: scripts/admin.sh revoke|reinstate [agent-id]      (development admin only)
set -euo pipefail
KEYCLOAK="${KEYCLOAK:-http://localhost:8081/realms/agentgw}"
GATEWAY="${GATEWAY:-http://localhost:8080}"
action="${1:-}"
agent="${2:-agent-1}"

case "$action" in
  revoke)    method=POST ;;
  reinstate) method=DELETE ;;
  *) echo "usage: $0 revoke|reinstate [agent-id]" >&2; exit 2 ;;
esac

token="$(curl -fsS -d client_id=demo-cli -d grant_type=password -d username=admin -d password=admin \
  "$KEYCLOAK/protocol/openid-connect/token" \
  | python3 -c 'import sys, json; print(json.load(sys.stdin)["access_token"])')"

curl -fsS -X "$method" -H "Authorization: Bearer $token" "$GATEWAY/admin/revocations/agents/$agent"
echo