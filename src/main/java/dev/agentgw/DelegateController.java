package dev.agentgw;

import java.util.Map;
import java.util.Optional;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DelegateController {

    private final DelegationService service;
    private final AgentAuthenticator agentAuthenticator;
    private final TokenIssuer tokenIssuer;
    private final RevocationStore revocations;
    private final AuditLogger audit;

    public DelegateController(DelegationService service,
                              AgentAuthenticator agentAuthenticator,
                              TokenIssuer tokenIssuer,
                              RevocationStore revocations,
                              AuditLogger audit) {
        this.service = service;
        this.agentAuthenticator = agentAuthenticator;
        this.tokenIssuer = tokenIssuer;
        this.revocations = revocations;
        this.audit = audit;
    }

    @PostMapping("/delegate")
    public ResponseEntity<Object> delegate(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "X-Agent-Token", required = false) String agentToken,
            @RequestBody DelegateRequest request) {

        String user = jwt.getSubject();
        if (user == null || user.isBlank()) {
            return deny(401, "user token has no subject", null, null, request);
        }
        if (agentToken == null || agentToken.isBlank()) {
            return deny(401, "agent token required", user, null, request);
        }

        Optional<String> authenticatedAgent = agentAuthenticator.authenticate(agentToken);
        if (authenticatedAgent.isEmpty()) {
            return deny(401, "invalid agent token", user, null, request);
        }
        String agent = authenticatedAgent.get();

        if (!agent.equals(request.agentId())) {
            return deny(403, "agent token does not match agentId", user, agent, request);
        }
        if (revocations.isAgentRevoked(agent)) {
            return deny(403, "agent is revoked", user, agent, request);
        }

        DelegationDecision decision = service.decide(request);
        if (!decision.allowed()) {
            return deny(403, decision.reason(), user, agent, request);
        }

        TokenIssuer.Issued issued = tokenIssuer.issueWithId(
                user, agent, decision.grantedScopes(), decision.audience(), decision.expiresAt());

        audit.allow("delegate", user, agent, AuditLogger.kv(
                "tokenId", issued.id(),
                "audience", decision.audience(),
                "requestedScopes", request.scopes(),
                "grantedScopes", decision.grantedScopes(),
                "ttlSeconds", request.ttlSeconds(),
                "expiresAt", decision.expiresAt().toString()));

        return ResponseEntity.ok(Map.of(
                "accessToken", issued.token(),
                "tokenId", issued.id(),
                "tokenType", "Bearer",
                "subject", user,
                "agent", agent,
                "audience", decision.audience(),
                "grantedScopes", decision.grantedScopes(),
                "expiresAt", decision.expiresAt().toString()));
    }

    private ResponseEntity<Object> deny(int status, String reason, String user, String agent,
                                        DelegateRequest request) {
        audit.deny("delegate", reason, user, agent, AuditLogger.kv(
                "claimedAgent", request.agentId(),
                "requestedScopes", request.scopes(),
                "ttlSeconds", request.ttlSeconds()));
        return ResponseEntity.status(status).body(Map.of("error", reason));
    }
}