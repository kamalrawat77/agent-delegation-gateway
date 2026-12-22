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

    private final AgentRegistry registry;

    public AgentController(AgentRegistry registry) {
        this.registry = registry;
    }

    @PostMapping
    public ResponseEntity<Object> register(@AuthenticationPrincipal Jwt jwt,
                                           @RequestBody RegisterAgentRequest request) {
        String owner = jwt.getSubject();
        if (owner == null || owner.isBlank()) {
            return ResponseEntity.status(401).body(Map.of("error", "user token has no subject"));
        }
        AgentRecord record = registry.register(request.agentId(), owner,
                request.purpose(), request.environment(), request.ttlDays());
        return ResponseEntity.status(201).body(AgentView.of(record));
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

    public record RenewRequest(int ttlDays) { }

    @PostMapping("/{agentId}/renew")
    public ResponseEntity<Object> renew(@AuthenticationPrincipal Jwt jwt,
                                        @PathVariable String agentId,
                                        @RequestBody RenewRequest request) {
        String owner = jwt.getSubject();
        if (owner == null || owner.isBlank()) {
            return ResponseEntity.status(401).body(Map.of("error", "user token has no subject"));
        }
        return ResponseEntity.ok(AgentView.of(registry.renew(agentId, owner, request.ttlDays())));
    }
}