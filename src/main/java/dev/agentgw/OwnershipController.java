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
    private final AuditLogger audit;

    public OwnershipController(OwnershipService service, AdminGuard guard, AuditLogger audit) {
        this.service = service;
        this.guard = guard;
        this.audit = audit;
    }

    @PostMapping("/events/owner-left")
    public ResponseEntity<Object> ownerLeft(@AuthenticationPrincipal Jwt jwt,
                                            @RequestBody OwnerLeftRequest request) {
        if (!guard.isAdmin(jwt)) {
            audit.deny("owner.left", "admin only", jwt.getSubject(), null,
                    AuditLogger.kvAs(jwt, "owner", request.ownerSub()));
            return notAdmin();
        }
        try {
            OwnershipService.LeaverResult result = service.ownerLeft(request.ownerSub());
            audit.allow("owner.left", jwt.getSubject(), null, AuditLogger.kvAs(jwt,
                    "owner", request.ownerSub(),
                    "orphaned", result.orphaned(),
                    "alreadyHandled", result.alreadyHandled(),
                    "orphanedAgents", result.orphanedAgents()));
            return ResponseEntity.ok(Map.of(
                    "ownerSub", request.ownerSub(),
                    "orphaned", result.orphaned(),
                    "alreadyHandled", result.alreadyHandled()));
        } catch (InvalidRequestException | ConflictException e) {
            audit.deny("owner.left", e.getMessage(), jwt.getSubject(), null,
                    AuditLogger.kvAs(jwt, "owner", request.ownerSub()));
            throw e;
        }
    }

    @PostMapping("/agents/{agentId}/transfer")
    public ResponseEntity<Object> transfer(@AuthenticationPrincipal Jwt jwt,
                                           @PathVariable String agentId,
                                           @RequestBody TransferRequest request) {
        Map<String, Object> details = AuditLogger.kvAs(jwt,
                "newOwner", request.newOwnerSub(), "ttlDays", request.ttlDays());
        if (!guard.isAdmin(jwt)) {
            audit.deny("agent.transfer", "admin only", jwt.getSubject(), agentId, details);
            return notAdmin();
        }
        try {
            AgentRecord moved = service.transfer(agentId, request.newOwnerSub(), request.ttlDays());
            audit.allow("agent.transfer", jwt.getSubject(), agentId, details);
            return ResponseEntity.ok(AgentView.of(moved));
        } catch (ConflictException | InvalidRequestException | NotFoundException e) {
            audit.deny("agent.transfer", e.getMessage(), jwt.getSubject(), agentId, details);
            throw e;
        }
    }

    private static ResponseEntity<Object> notAdmin() {
        return ResponseEntity.status(403).body(Map.of("error", "admin only"));
    }
}