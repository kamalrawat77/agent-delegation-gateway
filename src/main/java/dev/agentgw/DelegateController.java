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

    public DelegateController(DelegationService service,
                              AgentAuthenticator agentAuthenticator,
                              TokenIssuer tokenIssuer,
                              RevocationStore revocations) {
        this.service = service;
        this.agentAuthenticator = agentAuthenticator;
        this.tokenIssuer = tokenIssuer;
        this.revocations = revocations;
    }

    @PostMapping("/delegate")
    public ResponseEntity<Object> delegate(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "X-Agent-Token", required = false) String agentToken,
            @RequestBody DelegateRequest request) {
         
        if (jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            return ResponseEntity.status(401).body(Map.of("error", "user token has no subject"));
        }
                
        if (agentToken == null || agentToken.isBlank()) {
            return ResponseEntity.status(401).body(Map.of("error", "agent token required"));
        }

        Optional<String> authenticatedAgent = agentAuthenticator.authenticate(agentToken);
        if (authenticatedAgent.isEmpty()) {
            return ResponseEntity.status(401).body(Map.of("error", "invalid agent token"));
        }

        if (!authenticatedAgent.get().equals(request.agentId())) {
            return ResponseEntity.status(403)
                    .body(Map.of("error", "agent token does not match agentId"));
        }

        if (revocations.isAgentRevoked(authenticatedAgent.get())) {
            return ResponseEntity.status(403).body(Map.of("error", "agent is revoked"));
        }

        DelegationDecision decision = service.decide(request);

        if (!decision.allowed()) {
            return ResponseEntity.status(403).body(Map.of("error", decision.reason()));
        }

        TokenIssuer.Issued issued = tokenIssuer.issueWithId(
                jwt.getSubject(), authenticatedAgent.get(),
                decision.grantedScopes(), decision.audience(), decision.expiresAt());

        return ResponseEntity.ok(Map.of(
                "accessToken", issued.token(),
                "tokenId", issued.id(),
                "tokenType", "Bearer",
                "subject", jwt.getSubject(),
                "agent", authenticatedAgent.get(),
                "audience", decision.audience(),
                "grantedScopes", decision.grantedScopes(),
                "expiresAt", decision.expiresAt().toString()));
    }
}