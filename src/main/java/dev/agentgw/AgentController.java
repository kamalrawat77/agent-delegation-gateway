package dev.agentgw;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/agents")
public class AgentController {

    public record RenewRequest(int ttlDays) { }

    private final AgentRegistry registry;
    private final AuditLogger audit;

    public AgentController(AgentRegistry registry, AuditLogger audit) {
        this.registry = registry;
        this.audit = audit;
    }

    @PostMapping
    public ResponseEntity<Object> register(@AuthenticationPrincipal Jwt jwt,
                                           @RequestBody RegisterAgentRequest request) {
        String owner = jwt.getSubject();
        if (owner == null || owner.isBlank()) {
            audit.deny("agent.register", "user token has no subject", null, request.agentId(), null);
            return ResponseEntity.status(401).body(Map.of("error", "user token has no subject"));
        }
        // The purpose text is free text from the caller and is deliberately not logged.
        Map<String, Object> details = AuditLogger.kv(
                "environment", request.environment(), "ttlDays", request.ttlDays());
        try {
            AgentRecord record = registry.register(request.agentId(), owner,
                    request.purpose(), request.environment(), request.ttlDays());
            audit.allow("agent.register", owner, record.getAgentId(), details);
            return ResponseEntity.status(201).body(AgentView.of(record));
        } catch (ConflictException | InvalidRequestException e) {
            audit.deny("agent.register", e.getMessage(), owner, request.agentId(), details);
            throw e;
        }
    }

    @GetMapping("/{agentId}")
    public ResponseEntity<Object> get(@AuthenticationPrincipal Jwt jwt,
                                      @PathVariable String agentId) {
        Optional<AgentRecord> record = registry.find(agentId)
                .filter(r -> r.getOwnerSub().equals(jwt.getSubject()));
        if (record.isEmpty()) {
            return ResponseEntity.status(404).body(Map.of("error", "agent not found"));
        }
        return ResponseEntity.ok(AgentView.of(record.get()));
    }

    @GetMapping
    public List<AgentView> mine(@AuthenticationPrincipal Jwt jwt) {
        return registry.listByOwner(jwt.getSubject()).stream().map(AgentView::of).toList();
    }

    @PostMapping("/{agentId}/renew")
    public ResponseEntity<Object> renew(@AuthenticationPrincipal Jwt jwt,
                                        @PathVariable String agentId,
                                        @RequestBody RenewRequest request) {
        String owner = jwt.getSubject();
        if (owner == null || owner.isBlank()) {
            audit.deny("agent.renew", "user token has no subject", null, agentId, null);
            return ResponseEntity.status(401).body(Map.of("error", "user token has no subject"));
        }
        Map<String, Object> details = AuditLogger.kv("ttlDays", request.ttlDays());
        try {
            AgentRecord renewed = registry.renew(agentId, owner, request.ttlDays());
            audit.allow("agent.renew", owner, agentId,
                    AuditLogger.kv("ttlDays", request.ttlDays(), "expiresAt", renewed.getExpiresAt().toString()));
            return ResponseEntity.ok(AgentView.of(renewed));
        } catch (ConflictException | InvalidRequestException | NotFoundException e) {
            audit.deny("agent.renew", e.getMessage(), owner, agentId, details);
            throw e;
        }
    }
}