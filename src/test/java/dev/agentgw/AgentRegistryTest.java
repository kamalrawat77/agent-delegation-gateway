package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class AgentRegistryTest {

    @Autowired AgentRepository repository;
    @Autowired PolicyStore policyStore;

    private final Clock clock = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);
    private AgentRegistry registry;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        registry = new AgentRegistry(repository, policyStore, clock);
    }

    @Test
    void registerStoresAnActiveAgentWithAnExpiry() {
        registry.register("agent-1", "alice", "Ticket triage", "dev", 30);

        AgentRecord stored = registry.find("agent-1").orElseThrow();
        assertEquals("alice", stored.getOwnerSub());
        assertEquals("Ticket triage", stored.getPurpose());
        assertEquals(AgentState.ACTIVE, stored.getState());
        assertEquals(Instant.parse("2026-01-31T10:00:00Z"), stored.getExpiresAt());
    }

    @Test
    void registeringTheSameAgentTwiceIsAConflict() {
        registry.register("agent-1", "alice", "Ticket triage", "dev", 30);

        assertThrows(ConflictException.class,
                () -> registry.register("agent-1", "bob", "Hijack", "dev", 30));
        assertEquals("alice", registry.find("agent-1").orElseThrow().getOwnerSub());
    }

    @Test
    void agentWithoutAPolicyCannotBeRegistered() {
        assertThrows(InvalidRequestException.class,
                () -> registry.register("agent-404", "alice", "Nothing", "dev", 30));
    }

    @Test
    void lifetimeOutsideTheAllowedRangeIsRefused() {
        assertThrows(InvalidRequestException.class,
                () -> registry.register("agent-1", "alice", "x", "dev", 0));
        assertThrows(InvalidRequestException.class,
                () -> registry.register("agent-1", "alice", "x", "dev", 91));
    }

    @Test
    void unknownEnvironmentIsRefused() {
        assertThrows(InvalidRequestException.class,
                () -> registry.register("agent-1", "alice", "x", "staging", 30));
    }

    @Test
    void listByOwnerReturnsOnlyThatOwnersAgents() {
        registry.register("agent-1", "alice", "A", "dev", 30);
        registry.register("agent-2", "bob", "B", "dev", 30);

        List<AgentRecord> mine = registry.listByOwner("alice");

        assertEquals(1, mine.size());
        assertEquals("agent-1", mine.get(0).getAgentId());
    }
}