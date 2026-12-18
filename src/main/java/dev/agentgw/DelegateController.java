package dev.agentgw;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

@RestController
public class DelegateController {

    private final DelegationService service;

    public DelegateController(DelegationService service) {
        this.service = service;
    }

    @PostMapping("/delegate")
    public ResponseEntity<Object> delegate(@AuthenticationPrincipal Jwt jwt, 
                                            @RequestBody DelegateRequest request) {
        DelegationDecision decision = service.decide(request);

        if (!decision.allowed()) {
            return ResponseEntity.status(403).body(Map.of("error", decision.reason()));
        }
        return ResponseEntity.ok(Map.of(
                "subject", jwt.getSubject(),
                "grantedScopes", decision.grantedScopes(),
                "expiresAt", decision.expiresAt().toString()));
    }
}