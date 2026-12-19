package dev.agentgw;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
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
    private final Set<String> admins;

    public AdminController(RevocationStore revocations,
                           @Value("${gateway.admin-users:admin}") String[] adminUsers) {
        this.revocations = revocations;
        this.admins = new HashSet<>(Arrays.asList(adminUsers));
    }

    @PostMapping("/tokens/{tokenId}")
    public ResponseEntity<Object> revokeToken(@AuthenticationPrincipal Jwt jwt,
                                              @PathVariable String tokenId) {
        if (!isAdmin(jwt)) {
            return notAdmin();
        }
        revocations.revokeToken(tokenId);
        return ResponseEntity.ok(Map.of("revokedToken", tokenId));
    }

    @PostMapping("/agents/{agentId}")
    public ResponseEntity<Object> revokeAgent(@AuthenticationPrincipal Jwt jwt,
                                              @PathVariable String agentId) {
        if (!isAdmin(jwt)) {
            return notAdmin();
        }
        revocations.revokeAgent(agentId);
        return ResponseEntity.ok(Map.of("revokedAgent", agentId));
    }

    @DeleteMapping("/agents/{agentId}")
    public ResponseEntity<Object> reinstateAgent(@AuthenticationPrincipal Jwt jwt,
                                                 @PathVariable String agentId) {
        if (!isAdmin(jwt)) {
            return notAdmin();
        }
        revocations.reinstateAgent(agentId);
        return ResponseEntity.ok(Map.of("reinstatedAgent", agentId));
    }

    private boolean isAdmin(Jwt jwt) {
        return admins.contains(jwt.getClaimAsString("preferred_username"));
    }

    private static ResponseEntity<Object> notAdmin() {
        return ResponseEntity.status(403).body(Map.of("error", "admin only"));
    }
}