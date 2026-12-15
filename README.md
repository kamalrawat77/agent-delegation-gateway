# Agent Delegation Gateway

Scoped, short-lived, auditable and revocable delegated access for AI agents.
Status: week 1 (skeleton). See `docs/SPEC.md` for scope and milestones.

## Run (GitHub Codespaces or any machine with Docker + Java 21)
```bash
docker compose up -d                 # Keycloak on :8081 (admin/admin)
mvn spring-boot:run                  # gateway on :8080
curl localhost:8080/health           # {"status":"ok"}
```

## Get a user token (dev only, password grant)
```bash
curl -s -d 'client_id=demo-cli' -d 'grant_type=password' \
     -d 'username=alice' -d 'password=alice' \
     http://localhost:8081/realms/agentgw/protocol/openid-connect/token
```
Decode the `access_token` at jwt.io or with `jq` and base64 to inspect the claims.

## Tests
```bash
mvn -B verify
```

## Roadmap
UI, multi-tenancy, MCP integration.
