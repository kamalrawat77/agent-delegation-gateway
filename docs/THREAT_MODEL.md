# Threat model (fill in during weeks 3-7)

| Threat | Scenario | Mitigation | Test that proves it |
|---|---|---|---|
| Token theft | Agent token leaked | Short TTL, audience restriction, revocation | |
| Over-scoped delegation | Agent requests more than policy allows | Policy narrows scopes, deny by default | |
| Replay | Captured token reused | Short TTL, `jti` tracking | |
| Confused deputy | Token for tool A used at tool B | Audience check at each resource server | |
| Forged `act` claim | Caller edits claims | Signature validation, gateway-only minting | |
| Forged delegation token	| | RS256 signature, only the gateway holds the private key	| tokenSignedByAnotherKeyIsRejected | 
| Private key leak through JWKS | |	Publish public part only |	publishesOneRsaKeyWithoutAnyPrivatePart |
| Gateway token accepted as a user token | | User check trusts Keycloak's keys and issuer only | Manual check in Part E |
| Token for one API used at another (confused deputy)	| | aud claim, checked by each tool API (Task 8) |	Task 8 |
| Replay of a captured token	| | Short TTL now; jti tracking and revocation in week 5	| Week 5 |
