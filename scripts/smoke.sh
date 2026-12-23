#!/usr/bin/env bash
# End to end check of the packaged system: build the image, start everything with Docker Compose,
# run the demo agent against it, check the container, tear everything down.
set -euo pipefail
cd "$(dirname "$0")/.."

OUT="$(mktemp)"

cleanup() {
  status=$?
  if [ "$status" -ne 0 ]; then
    echo "---- smoke test failed (exit $status); container logs follow ----"
    docker compose --profile full logs --no-color --tail=80 || true
  fi
  docker compose --profile full down -v || true
  rm -f "$OUT"
  exit "$status"
}
trap cleanup EXIT

wait_for() {   # name url tries
  local name=$1 url=$2 tries=$3
  for _ in $(seq 1 "$tries"); do
    if curl -fsS -o /dev/null "$url"; then
      echo "$name is up"
      return 0
    fi
    sleep 3
  done
  echo "$name did not come up in time: $url" >&2
  return 1
}

docker compose --profile full up -d --build
wait_for keycloak "http://localhost:8081/realms/agentgw/.well-known/openid-configuration" 60
wait_for gateway  "http://localhost:8080/health" 40

python3 demo/agent.py | tee "$OUT"
if grep -q "eyJ" "$OUT"; then
  echo "a token was printed by the agent" >&2
  exit 1
fi

uid="$(docker compose --profile full exec -T gateway id -u)"
if [ "$uid" != "10001" ]; then
  echo "the gateway container is not running as the unprivileged user (uid $uid)" >&2
  exit 1
fi

delegations="$(docker compose --profile full exec -T gateway grep -c '"event":"delegate"' /app/logs/audit.log || true)"
if [ "${delegations:-0}" -lt 1 ]; then
  echo "no delegation was written to the audit log inside the container" >&2
  exit 1
fi

echo "smoke test passed"