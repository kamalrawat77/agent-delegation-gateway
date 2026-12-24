#!/usr/bin/env bash
# A fresh system for a demo or a screen recording: everything rebuilt and started from nothing.
set -euo pipefail
cd "$(dirname "$0")/.."

wait_for() {   # name url tries
  local name=$1 url=$2 tries=$3
  for _ in $(seq 1 "$tries"); do
    if curl -fsS -o /dev/null "$url"; then echo "$name is up"; return 0; fi
    sleep 3
  done
  echo "$name did not come up in time: $url" >&2
  return 1
}

docker compose --profile full down -v >/dev/null 2>&1 || true
docker compose --profile full up -d --build
wait_for keycloak "http://localhost:8081/realms/agentgw/.well-known/openid-configuration" 60
wait_for gateway  "http://localhost:8080/health" 40
echo "ready: run  python3 demo/agent.py"