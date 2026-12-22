package dev.agentgw;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin")
public class OwnershipController {

    public record OwnerLeftRequest(String ownerSub) { }

    public record TransferRequest(String newOwnerSub, int ttlDays) { }

    private final OwnershipService service;
    private final AdminGuard guard;

    public OwnershipController(OwnershipService service, AdminGuard guard) {
        this.service = service;
        this.guard = guard;
    }

    @PostMapping("/events/owner-left")
    public ResponseEntity<Object> ownerLeft(@AuthenticationPrincipal Jwt jwt,
                                            @RequestBody OwnerLeftRequest request) {
        if (!guard.isAdmin(jwt)) {
            return notAdmin();
        }
        OwnershipService.LeaverResult result = service.ownerLeft(request.ownerSub());
        return ResponseEntity.ok(Map.of(
                "ownerSub", request.ownerSub(),
                "orphaned", result.orphaned(),
                "alreadyHandled", result.alreadyHandled()));
    }

    @PostMapping("/agents/{agentId}/transfer")
    public ResponseEntity<Object> transfer(@AuthenticationPrincipal Jwt jwt,
                                           @PathVariable String agentId,
                                           @RequestBody TransferRequest request) {
        if (!guard.isAdmin(jwt)) {
            return notAdmin();
        }
        AgentRecord moved = service.transfer(agentId, request.newOwnerSub(), request.ttlDays());
        return ResponseEntity.ok(AgentView.of(moved));
    }

    private static ResponseEntity<Object> notAdmin() {
        return ResponseEntity.status(403).body(Map.of("error", "admin only"));
    }
}