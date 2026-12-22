package dev.agentgw;

import java.util.List;
import java.util.Map;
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
@RequestMapping("/tools/tickets")
public class TicketToolController {

    public record CommentRequest(String text) {
        public CommentRequest {
            if (text == null || text.isBlank()) {
                throw new IllegalArgumentException("text is required");
            }
        }
    }

    private final AuditLogger audit;

    public TicketToolController(AuditLogger audit) {
        this.audit = audit;
    }

    @GetMapping
    public Map<String, Object> list(@AuthenticationPrincipal Jwt jwt) {
        audit.allow("tool.call", jwt.getSubject(), actorOf(jwt),
                AuditLogger.kv("tool", "tickets.list", "tokenId", jwt.getId()));
        return Map.of(
                "tickets", List.of(
                        Map.of("id", "T-1", "title", "Printer on fire"),
                        Map.of("id", "T-2", "title", "VPN down")),
                "onBehalfOf", jwt.getSubject(),
                "actor", actorOf(jwt));
    }

    @PostMapping("/{id}/comments")
    public ResponseEntity<Map<String, Object>> comment(@AuthenticationPrincipal Jwt jwt,
                                                       @PathVariable String id,
                                                       @RequestBody CommentRequest request) {
        // The comment text itself is deliberately not logged.
        audit.allow("tool.call", jwt.getSubject(), actorOf(jwt),
                AuditLogger.kv("tool", "tickets.comment", "ticketId", id, "tokenId", jwt.getId()));
        return ResponseEntity.status(201).body(Map.of(
                "ticketId", id,
                "comment", request.text(),
                "onBehalfOf", jwt.getSubject(),
                "author", actorOf(jwt)));
    }

    private static String actorOf(Jwt jwt) {
        return String.valueOf(jwt.getClaimAsMap("act").get("sub"));
    }
}