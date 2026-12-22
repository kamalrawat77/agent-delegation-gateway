# Audit log

Every security decision is written as one JSON line to the `AUDIT` logger
(`logs/audit.log`, rolled daily, 90 days / 2 GB). It is kept apart from the application log.

## Fields

| Field | Meaning |
|---|---|
| ts | UTC timestamp |
| requestId | Correlates all lines of one HTTP request (also returned as `X-Request-Id`) |
| event | What happened (see below) |
| outcome | `allow`, `deny`, or `ok` (action by the gateway itself) |
| reason | Why a request was refused, or why the gateway acted |
| user | Keycloak subject of the human, or `system` |
| agent | The agent, only when its identity was verified |
| details | Event specific facts (scopes, token ID, path, ...) |

## Events

delegate, authenticate, authorize, tool.call, revoke.token, revoke.agent, reinstate.agent,
owner.left, agent.transfer, agent.register, agent.renew, agent.suspend, agent.decommission

## Rules

- Tokens, secrets and free text are never logged. Token IDs (`jti`) are.
- Unverified claims are stored as `claimedAgent`, never in `agent`.
- Values are JSON encoded, clipped to 200 characters, and lists to 50 entries.
- If an audit write fails, the request still completes (availability over completeness).