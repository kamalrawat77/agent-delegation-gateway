# Threat model (fill in during weeks 3-7)

| Threat | Scenario | Mitigation | Test that proves it |
|---|---|---|---|
| Token theft | Agent token leaked | Short TTL, audience restriction, revocation | |
| Over-scoped delegation | Agent requests more than policy allows | Policy narrows scopes, deny by default | |
| Replay | Captured token reused | Short TTL, `jti` tracking | |
| Confused deputy | Token for tool A used at tool B | Audience check at each resource server | |
| Forged `act` claim | Caller edits claims | Signature validation, gateway-only minting | |
