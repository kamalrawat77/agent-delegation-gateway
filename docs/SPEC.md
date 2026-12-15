# Spec: Agent Delegation Gateway

A service that lets an AI agent act on a user's behalf with scoped, short-lived,
auditable and revocable access.

## Design decision (week 2)
The gateway implements an RFC 8693-style token exchange endpoint itself:
1. Validate the user's Keycloak access token (signature via JWKS, issuer, expiry).
2. Apply policy for the requesting agent.
3. Mint a new short-lived JWT signed by the gateway, with narrowed scope, a specific
   audience, and an `act` claim identifying the agent.
The resource server validates the gateway's tokens, not Keycloak's.

## In scope
1. Delegation endpoint (token exchange, narrowed scopes, short TTL, audience, `act` claim)
2. Policy engine (YAML per agent: allowed tools/scopes, max TTL, high-risk scope requires approval)
3. Protected tool API (validates signature, audience, expiry, `act`)
4. Revocation (kill switch per agent or delegation)
5. Audit log (structured JSON for every decision, plus one query endpoint)
6. Threat model and negative tests proving each attack is blocked

## Out of scope (README roadmap only)
UI, multi-tenancy, custom IdP, full MCP support.

## Milestones
| Week | Deliverable |
|---|---|
| 1 | Repo, spec, Keycloak running, user token obtained and decoded, CI green |
| 2 | Token exchange endpoint with hard-coded policy |
| 3 | YAML policy engine, scope narrowing, TTL limits, unit tests |
| 4 | Protected tool API with full validation, integration tests |
| 5 | Revocation and approval flag for high-risk scopes |
| 6 | Audit log, query endpoint, demo agent end to end |
| 7 | Threat model, negative tests, architecture diagram, README |
| 8 | Demo video (3 min), write-up post, polish, publish |

## Cut order if behind
Drop the approval flag, then the query endpoint. Never drop the threat model or negative tests.

## Definition of done
- `docker compose up` plus the demo runs in under 10 minutes for a stranger
- CI green, including attack-scenario tests
- README has architecture diagram, threat model summary, and "what I would do next"
