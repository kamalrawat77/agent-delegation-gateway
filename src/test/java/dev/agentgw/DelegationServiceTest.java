package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DelegationServiceTest {

    private final Instant now = Instant.parse("2026-01-01T10:00:00Z");
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);

    private final PolicyStore policies = new PolicyStore(Map.of(
            "agent-1", new AgentPolicy(Set.of("tickets:read", "tickets:comment"),
                    Duration.ofMinutes(5), "tickets-api"),
            "agent-2", new AgentPolicy(Set.of("tickets:read"),
                    Duration.ofMinutes(2), "tickets-api")));

    private final Map<String, AgentRecord> registered = new HashMap<>();

    private final DelegationService service = new DelegationService(
            policies, id -> Optional.ofNullable(registered.get(id)), new TokenTimer(clock));

    @BeforeEach
    void registerAgents() {
        registered.put("agent-1", activeAgent("agent-1"));
        registered.put("agent-2", activeAgent("agent-2"));
    }

    private AgentRecord activeAgent(String id) {
        return new AgentRecord(id, "alice", "test", "dev", now, now.plus(Duration.ofDays(30)));
    }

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

        assertEquals(Instant.parse("2026-01-01T10:05:00Z"), service.decide(request).expiresAt());
    }

    @Test
    void eachAgentGetsItsOwnTtlCap() {
        DelegateRequest request = new DelegateRequest("agent-2", Set.of("tickets:read"), 3600);

        assertEquals(Instant.parse("2026-01-01T10:02:00Z"), service.decide(request).expiresAt());
    }

    @Test
    void oneAgentsPolicyDoesNotApplyToAnother() {
        DelegateRequest request = new DelegateRequest("agent-2", Set.of("tickets:comment"), 60);

        DelegationDecision decision = service.decide(request);

        assertFalse(decision.allowed());
        assertEquals("no requested scope is allowed", decision.reason());
    }

    @Test
    void agentWithoutPolicyIsDenied() {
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

    @Test
    void unregisteredAgentIsDenied() {
        registered.remove("agent-1");
        DelegateRequest request = new DelegateRequest("agent-1", Set.of("tickets:read"), 60);

        DelegationDecision decision = service.decide(request);

        assertFalse(decision.allowed());
        assertEquals("agent not registered", decision.reason());
    }

    @Test
    void suspendedAgentIsDenied() {
        registered.get("agent-1").changeState(AgentState.SUSPENDED, now);
        DelegateRequest request = new DelegateRequest("agent-1", Set.of("tickets:read"), 60);

        DelegationDecision decision = service.decide(request);

        assertFalse(decision.allowed());
        assertEquals("agent is not active", decision.reason());
    }

    @Test
    void agentWithAnExpiredRegistrationIsDenied() {
        registered.put("agent-1", new AgentRecord("agent-1", "alice", "test", "dev",
                now.minus(Duration.ofDays(2)), now.minus(Duration.ofDays(1))));
        DelegateRequest request = new DelegateRequest("agent-1", Set.of("tickets:read"), 60);

        DelegationDecision decision = service.decide(request);

        assertFalse(decision.allowed());
        assertEquals("agent registration expired", decision.reason());
    }
}