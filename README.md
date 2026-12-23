# Agent Delegation Gateway

Scoped, short-lived, auditable and revocable delegated access for AI agents.

An agent acting for a user should not hold the user's full token or a shared service account. The gateway checks who the user is, checks which agent is calling, applies policy, and grants only the narrowed access.

**Status:** `/delegate` authenticates the user (Keycloak JWT) and the agent (its own JWT), then narrows scopes and caps the lifetime by policy. It does **not** mint a delegation token yet (next step). See `docs/SPEC.md` for scope and milestones.

## How it works

```
User token  (Keycloak, sub=alice)  --Authorization: Bearer-->  Gateway
Agent token (Keycloak, azp=agent-1) --X-Agent-Token---------->  Gateway

Gateway:
  1. Validate user token   (signature via Keycloak JWKS, issuer, expiry)  -> 401 if invalid
  2. Validate agent token  (same checks), read its client ID (azp)        -> 401 if missing/invalid
  3. Agent in token must equal agentId in the body                        -> 403 if not
  4. Look up the agent's policy                                           -> 403 if unknown
  5. Narrow requested scopes to the allowed ones (deny by default)        -> 403 if none left
  6. Cap TTL at the policy maximum, compute expiry
  7. Respond with subject, agent, grantedScopes, expiresAt
```

The agent identity comes from the signed token, never from the request body. The body value is only compared against it.

## Requirements

- GitHub Codespaces (recommended) or any machine with Java 21, Maven and Docker
- The devcontainer pins Ubuntu 24.04, Java 21 and Maven, and installs Docker

## Run

```bash
docker compose up -d          # Keycloak on :8081 (admin/admin), realm "agentgw" imported
mvn spring-boot:run           # gateway on :8080
curl localhost:8080/health    # {"status":"ok"}
```

## Try it

Tokens last about 5 minutes. Fetch fresh ones if you pause.

```bash
# User token (dev only: password grant)
TOKEN=$(curl -s -d 'client_id=demo-cli' -d 'grant_type=password' \
  -d 'username=alice' -d 'password=alice' \
  http://localhost:8081/realms/agentgw/protocol/openid-connect/token \
  | sed -E 's/.*"access_token":"([^"]+)".*/\1/')

# Agent token (client credentials)
AGENT=$(curl -s -d 'client_id=agent-1' -d 'client_secret=agent-1-secret' \
  -d 'grant_type=client_credentials' \
  http://localhost:8081/realms/agentgw/protocol/openid-connect/token \
  | sed -E 's/.*"access_token":"([^"]+)".*/\1/')

BODY='{"agentId":"agent-1","scopes":["tickets:read","tickets:delete"],"ttlSeconds":600}'

curl -s -X POST localhost:8080/delegate \
  -H "Authorization: Bearer $TOKEN" -H "X-Agent-Token: $AGENT" \
  -H 'Content-Type: application/json' -d "$BODY"
```

Expected: `200` with `subject`, `agent`, `grantedScopes` (only `tickets:read`) and an `expiresAt` five minutes ahead.

### Response codes

| Situation | Status |
|---|---|
| Missing or invalid user token | 401 |
| Missing or invalid agent token | 401 |
| Agent token does not match `agentId` in the body | 403 |
| Unknown agent, or no requested scope is allowed | 403 |
| Invalid body (blank agentId, empty scopes, ttl <= 0) | 400 |
| Success | 200 |

## Test

```bash
mvn -B verify
```

Controller tests use a pretend user token and a mocked agent authenticator, so they need no Keycloak. CI runs the same command on Java 21.

## Project layout

| Path | Purpose |
|---|---|
| `src/main/java/dev/agentgw` | Gateway code (controller, decision service, policy, timer, security config) |
| `src/test/java/dev/agentgw` | Tests (JUnit 5, MockMvc, Mockito) |
| `keycloak/realm-agentgw.json` | Dev realm: user `alice`, clients `demo-cli` and `agent-1` |
| `docker-compose.yml` | Keycloak for local development |
| `.devcontainer/` | Codespaces environment (Java 21, Maven, Docker) |
| `.github/workflows/ci.yml` | CI: `mvn -B verify` on Java 21 |
| `docs/` | Spec, threat model |

## Troubleshooting

- **`curl` prints nothing:** a 401 or 403 has no body. Add `-i` to see the status. The most common cause is an expired token, so fetch a fresh one.
- **`java: command not found` or Java is not 21:** the devcontainer build failed and Codespaces used a recovery container. Open **Codespaces: View Creation Log**, look for the first `ERROR`, fix `.devcontainer/devcontainer.json`, then run **Codespaces: Full Rebuild Container**.
- **Tests fail with a Byte Buddy "Java 25" error:** the JVM is newer than Spring Boot 3.3.5's Mockito supports. Use Java 21.
- **Keycloak changes not applied:** the realm imports only on a fresh container. Run `docker compose down` then `docker compose up -d`.
- **Hidden folders missing after a browser upload:** push with `git` from the terminal, not the upload page.

## Known trade-offs (development setup)

- The agent secret and the password grant are for local development only. Real deployments use a secret store and a browser login flow, and never commit secrets.
- Policy is hard-coded for `agent-1` (scopes `tickets:read`, `tickets:comment`, max TTL 5 minutes). It moves to a YAML file next.
- The default 60-second clock-skew tolerance of JWT validation is a deliberate trade-off to review for short-lived tokens.
- The signing key is ephemeral, so a restart invalidates every token.

## Roadmap

1. Mint the gateway's own short-lived JWT (`sub` = user, `act` = agent, scope, audience, expiry)
2. YAML policy engine
3. Protected tool API that validates the gateway's tokens
4. Revocation and agent lifecycle (owner, expiry, states, owner-left handling)
5. Audit log and threat model with attack tests
6. Dockerfile, Dependabot, image scan
7. UI, multi-tenancy and MCP integration are out of scope for now


## Run everything in containers

    docker compose --profile full up -d --build      # Keycloak + the gateway image
    python3 demo/agent.py                            # the demo agent against it
    docker compose --profile full down -v            # stop, delete the volumes

`./scripts/smoke.sh` does all of that, checks that the container runs as an unprivileged user and
that the audit log is written, and tears everything down. CI runs it on every push.

The image is a multi-stage build (Maven stage, then a Java 21 runtime), runs as uid 10001, keeps the
database and the audit log on named volumes, and contains no secrets. Development secrets live in
`keycloak/realm-agentgw.json` only.
