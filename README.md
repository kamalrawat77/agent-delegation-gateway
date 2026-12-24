# Agent Delegation Gateway

[![CI](https://github.com/kamalrawat77/agent-delegation-gateway/actions/workflows/ci.yml/badge.svg)](https://github.com/kamalrawat77/agent-delegation-gateway/actions/workflows/ci.yml)

Scoped, short-lived, auditable and revocable access for AI agents that act on behalf of users.

**Demo (3 minutes): VIDEO_URL_to_be_recorded**

## The problem

An AI agent that acts for a user usually gets one of two bad credentials:

- **The user's own token.** It is too powerful, it never narrows, and the agent's actions cannot be told apart from the user's.
- **A shared service account.** It has no link back to the user, so nothing can be audited or revoked per person.

## What this does

The gateway sits between the agent and the tools. The user's app presents the user's token, the agent presents
its own, and the gateway answers with a **new token that is narrow, short-lived, tied to both identities and revocable**.

| Without the gateway | With the gateway |
|---|---|
| The agent holds the user's full access | The agent holds only the granted scopes, for minutes |
| "Who did this?" has no answer | Every call names the user, the agent, the token and the request |
| A stolen token works anywhere, for hours | It works for one API and expires fast |
| No kill switch | Per-token and per-agent revocation, effective immediately |
| Agents live forever | Every agent has an owner and an expiry, and is retired when the owner leaves |

## How it works

```mermaid
sequenceDiagram
    autonumber
    participant U as User app
    participant K as Keycloak
    participant A as Agent
    participant G as Gateway
    participant T as Tool API

    U->>K: log in
    K-->>U: user token (sub = alice)
    A->>K: client credentials
    K-->>A: agent token (azp = agent-1)
    A->>G: POST /delegate (both tokens, scopes, ttl)
    Note over G: verify both tokens, check the agent registry,<br/>apply policy, narrow the scopes, cap the lifetime
    G-->>A: delegation token (sub = alice, act = agent-1, scope, aud, exp, jti)
    A->>T: call a tool with the delegation token
    Note over T: signature, issuer, expiry, audience, actor,<br/>revocation, scope
    T-->>A: 200, 401 or 403
    Note over G,T: every decision is written to the audit log
```

The delegation token is signed by the gateway and published at `/.well-known/jwks.json`:

| Claim | Meaning |
|---|---|
| `sub` | The user who delegated |
| `act.sub` | The agent acting for the user (RFC 8693 delegation semantics) |
| `scope` | Only what policy granted |
| `aud` | The one API this token is for |
| `exp`, `iat` | Short lifetime, capped by policy |
| `jti` | Token ID, used for revocation and audit (the token itself is never logged) |

### Agent lifecycle

Every agent has an owner, a purpose, an environment and an expiry.

```mermaid
stateDiagram-v2
    [*] --> ACTIVE: register
    ACTIVE --> ORPHANED: owner left
    ACTIVE --> SUSPENDED: registration expired
    ORPHANED --> SUSPENDED: grace period over
    ORPHANED --> ACTIVE: transfer
    SUSPENDED --> ACTIVE: transfer
    SUSPENDED --> DECOMMISSIONED: retention period over
    DECOMMISSIONED --> [*]
```

When an owner leaves, the agents are orphaned and their live tokens die at once. A token issued before access ended
stays dead even after the agent is reactivated.

## Quick start

Needs Docker and Python 3.

```bash
docker compose --profile full up -d --build    # Keycloak and the gateway
python3 demo/agent.py                          # a demo agent runs the whole flow
docker compose --profile full down -v          # stop and delete everything
```

The agent asks for three scopes, is granted two, uses the tool, and is refused when it tries to go further.
Abridged output:

```
== 3. Ask the gateway for delegated access (I ask for more than I should get)
   asked for : tickets:comment, tickets:delete, tickets:read
   granted   : tickets:comment, tickets:read
== 6. Try something I was never granted: delete T-1
   answer 403: not permitted by policy
```

`./scripts/smoke.sh` runs all of this, checks the container and the audit log, and tears it down. CI runs it on every push.

## API

| Endpoint | Caller | Purpose |
|---|---|---|
| `POST /delegate` | Agent, with a user token and an agent token | Get a delegation token |
| `GET /tools/tickets`, `POST /tools/tickets/{id}/comments` | Agent, with a delegation token | Example tool API (scopes `tickets:read`, `tickets:comment`) |
| `GET /.well-known/jwks.json` | Anyone | The gateway's public signing key |
| `POST /agents`, `GET /agents`, `GET /agents/{id}`, `POST /agents/{id}/renew` | Owner | Register and manage your agents |
| `POST /admin/revocations/tokens/{id}`, `POST` or `DELETE /admin/revocations/agents/{id}` | Admin | Kill switch |
| `POST /admin/events/owner-left`, `POST /admin/agents/{id}/transfer` | Admin | Leaver and mover handling |
| `GET /health` | Anyone | Liveness |

| Status | Meaning |
|---|---|
| 401 | I cannot trust this token (missing, invalid, expired, revoked) |
| 403 | I trust it and the answer is no (policy, scope, not an admin) |
| 400, 404, 409 | Invalid input, not found (also for other people's agents), conflict |

## Security properties, and the tests that prove them

| Property | Test |
|---|---|
| Unsigned, algorithm-confused and key-ID-spoofed tokens are refused | [`ToolApiAttackTest`](src/test/java/dev/agentgw/ToolApiAttackTest.java) |
| Tampering with scope, user or agent breaks the signature | [`ToolApiAttackTest`](src/test/java/dev/agentgw/ToolApiAttackTest.java) |
| A token for another API or issuer is refused | [`ToolApiAttackTest`](src/test/java/dev/agentgw/ToolApiAttackTest.java) |
| Lifetime can never exceed policy, scopes cannot be smuggled | [`DelegateAttackTest`](src/test/java/dev/agentgw/DelegateAttackTest.java) |
| The agent's identity comes from its signed token, never the request body | [`DelegateControllerTest`](src/test/java/dev/agentgw/DelegateControllerTest.java) |
| Revocation takes effect before expiry | [`TicketToolControllerTest`](src/test/java/dev/agentgw/TicketToolControllerTest.java) |
| Old tokens stay dead after an agent is reactivated | [`PrivilegeAndLifecycleAttackTest`](src/test/java/dev/agentgw/PrivilegeAndLifecycleAttackTest.java) |
| The audit log records every decision and never a token | [`AuditTrailTest`](src/test/java/dev/agentgw/AuditTrailTest.java) |
| A sweeper retires expired and orphaned agents, one step at a time | [`LifecycleSweeperTest`](src/test/java/dev/agentgw/LifecycleSweeperTest.java) |

The full list of threats, mitigations and tests is in [`docs/THREAT_MODEL.md`](docs/THREAT_MODEL.md).
The audit log format is in [`docs/AUDIT.md`](docs/AUDIT.md), and the supply chain measures are in
[`docs/SUPPLY_CHAIN.md`](docs/SUPPLY_CHAIN.md).

## Design decisions

- **The gateway mints its own token** instead of using Keycloak's token exchange, so policy, the `act` claim,
  revocation and audit are explicit and testable. The cost is one more service to run and to trust.
- **Deny by default.** No policy, no registration, no matching scope, or no admin rights means no access.
- **Two kinds of revocation.** An administrator's kill switch can be undone. A lifecycle revocation sets a cutoff time:
  tokens issued before it never come back.
- **Fail closed on time.** A token is expired at its expiry instant, and the tool API tolerates only 5 seconds of clock skew.
- **Audit first-class.** Events are JSON lines in their own logger and file, with a request ID, and never contain tokens.

## Development

Needs Java 21 (enforced by the build), Maven and Docker.

```bash
docker compose up -d                  # Keycloak only
mvn spring-boot:run                   # the gateway on :8080
mvn -B verify                         # Java tests
python3 -m unittest discover -s demo -p "test_*.py"
```

| Path | Purpose |
|---|---|
| `src/main/java/dev/agentgw` | Gateway code |
| `src/test/java/dev/agentgw` | Unit, integration and attack tests |
| `demo/` | The demo agent (Python, standard library only) and its tests |
| `keycloak/realm-agentgw.json` | Development realm with development secrets |
| `scripts/` | Smoke test, demo helpers |
| `docs/` | Threat model, audit format, supply chain notes |

## Limitations

This is a **prototype**, built to demonstrate the design.

- State is in memory or in an embedded H2 database, and the signing key is generated at startup: **a restart invalidates every token**,
  and a second gateway instance would need a shared revocation store, a shared database and a managed key.
- A stolen bearer token can be replayed until it expires or is revoked. Sender-constrained tokens (DPoP or mTLS) would close that gap.
- Development secrets are in the realm file, there is no TLS, and Keycloak runs in development mode.
- Administrators are a list of usernames, and the leaver event is triggered by hand. Production would use IdP roles and an IdP or HR event feed.
- No rate limiting, and the audit file is not tamper proof.

## Roadmap

Key rotation and KMS, a shared revocation store, DPoP, shipping audit events off the host, approval for high-risk scopes,
owner-initiated transfer with the new owner's acceptance, MCP integration.

## License

Apache-2.0. See [LICENSE](LICENSE).
