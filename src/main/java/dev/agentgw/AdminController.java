package dev.agentgw;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/revocations")
public class AdminController {

    private final RevocationStore revocations;
    private final AdminGuard guard;
    private final AuditLogger audit;

    public AdminController(RevocationStore revocations, AdminGuard guard, AuditLogger audit) {
        this.revocations = revocations;
        this.guard = guard;
        this.audit = audit;
    }

    @PostMapping("/tokens/{tokenId}")
    public ResponseEntity<Object> revokeToken(@AuthenticationPrincipal Jwt jwt,
                                              @PathVariable String tokenId) {
        if (!guard.isAdmin(jwt)) {
            return notAdmin(jwt, "revoke.token", null, AuditLogger.kvAs(jwt, "tokenId", tokenId));
        }
        revocations.revokeToken(tokenId);
        audit.allow("revoke.token", jwt.getSubject(), null, AuditLogger.kvAs(jwt, "tokenId", tokenId));
        return ResponseEntity.ok(Map.of("revokedToken", tokenId));
    }

    @PostMapping("/agents/{agentId}")
    public ResponseEntity<Object> revokeAgent(@AuthenticationPrincipal Jwt jwt,
                                              @PathVariable String agentId) {
        if (!guard.isAdmin(jwt)) {
            return notAdmin(jwt, "revoke.agent", agentId, AuditLogger.kvAs(jwt));
        }
        revocations.revokeAgent(agentId);
        audit.allow("revoke.agent", jwt.getSubject(), agentId, AuditLogger.kvAs(jwt));
        return ResponseEntity.ok(Map.of("revokedAgent", agentId));
    }

    @DeleteMapping("/agents/{agentId}")
    public ResponseEntity<Object> reinstateAgent(@AuthenticationPrincipal Jwt jwt,
                                                 @PathVariable String agentId) {
        if (!guard.isAdmin(jwt)) {
            return notAdmin(jwt, "reinstate.agent", agentId, AuditLogger.kvAs(jwt));
        }
        revocations.reinstateAgent(agentId);
        audit.allow("reinstate.agent", jwt.getSubject(), agentId, AuditLogger.kvAs(jwt));
        return ResponseEntity.ok(Map.of("reinstatedAgent", agentId));
    }

    private ResponseEntity<Object> notAdmin(Jwt jwt, String event, String agent,
                                            Map<String, Object> details) {
        audit.deny(event, "admin only", jwt.getSubject(), agent, details);
        return ResponseEntity.status(403).body(Map.of("error", "admin only"));
    }
}