package dev.agentgw;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import java.util.Optional;
import org.springframework.web.bind.annotation.RequestHeader;

@RestController
public class DelegateController {

    private final DelegationService service;
    private final AgentAuthenticator agentAuthenticator;
    private final TokenIssuer tokenIssuer;

    public DelegateController(DelegationService service,
                            AgentAuthenticator agentAuthenticator,
                            TokenIssuer tokenIssuer) {
        this.service = service;
        this.agentAuthenticator = agentAuthenticator;
        this.tokenIssuer = tokenIssuer;
    }

@PostMapping("/delegate")
public ResponseEntity<Object> delegate(
        @AuthenticationPrincipal Jwt jwt,
        @RequestHeader(value = "X-Agent-Token", required = false) String agentToken,
        @RequestBody DelegateRequest request) {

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

            DelegationDecision decision = service.decide(request);

            if (!decision.allowed()) {
                return ResponseEntity.status(403).body(Map.of("error", decision.reason()));
            }
            
            String accessToken = tokenIssuer.issue(
                    jwt.getSubject(), authenticatedAgent.get(),
                    decision.grantedScopes(), decision.audience(), decision.expiresAt());

            return ResponseEntity.ok(Map.of(
                    "accessToken", accessToken,
                    "tokenType", "Bearer",
                    "subject", jwt.getSubject(),
                    "agent", authenticatedAgent.get(),
                    "audience", decision.audience(),
                    "grantedScopes", decision.grantedScopes(),
                    "expiresAt", decision.expiresAt().toString()));
        }
}