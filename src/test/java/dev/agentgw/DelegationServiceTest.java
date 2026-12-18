package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DelegationServiceTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);
    private final DelegationService service =
            new DelegationService(new PolicyStore(), new TokenTimer(clock));

    @Test
    void allowedScopesAreGrantedAndExtraScopesDropped() {
        DelegateRequest request =
                new DelegateRequest("agent-1", Set.of("tickets:read", "tickets:delete"), 120);

        DelegationDecision decision = service.decide(request);

        assertTrue(decision.allowed());
        assertEquals(Set.of("tickets:read"), decision.grantedScopes());
        assertEquals(Instant.parse("2026-01-01T10:02:00Z"), decision.expiresAt());
        assertEquals("tickets-api", decision.audience());
    }

    @Test
    void ttlIsCappedAtPolicyMaximum() {
        DelegateRequest request = new DelegateRequest("agent-1", Set.of("tickets:read"), 3600);

        DelegationDecision decision = service.decide(request);

        assertEquals(Instant.parse("2026-01-01T10:05:00Z"), decision.expiresAt());
    }

    @Test
    void unknownAgentIsDenied() {
        DelegateRequest request = new DelegateRequest("agent-999", Set.of("tickets:read"), 60);

        DelegationDecision decision = service.decide(request);

        assertFalse(decision.allowed());
        assertEquals("unknown agent", decision.reason());
    }

    @Test
    void noAllowedScopeIsDenied() {
        DelegateRequest request = new DelegateRequest("agent-1", Set.of("tickets:delete"), 60);

        DelegationDecision decision = service.decide(request);

        assertFalse(decision.allowed());
        assertEquals("no requested scope is allowed", decision.reason());
    }
}