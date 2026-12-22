package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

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

    private AgentRegistry registryAt(String time) {
        return new AgentRegistry(repository, policyStore,
                Clock.fixed(Instant.parse(time), ZoneOffset.UTC));
    }

    @Test
    void renewExtendsAnActiveRegistration() {
        registry.register("agent-1", "alice", "Ticket triage", "dev", 30);   // expires 2026-01-31

        AgentRecord renewed = registryAt("2026-01-11T10:00:00Z").renew("agent-1", "alice", 60);

        assertEquals(Instant.parse("2026-03-12T10:00:00Z"), renewed.getExpiresAt());
        assertEquals(Instant.parse("2026-03-12T10:00:00Z"),
                registry.find("agent-1").orElseThrow().getExpiresAt());
    }

    @Test
    void renewByAnotherUserIsNotFound() {
        registry.register("agent-1", "alice", "Ticket triage", "dev", 30);

        assertThrows(NotFoundException.class, () -> registry.renew("agent-1", "bob", 30));
    }

    @Test
    void renewalThatDoesNotExtendTheRegistrationIsRefused() {
        registry.register("agent-1", "alice", "Ticket triage", "dev", 30);

        assertThrows(InvalidRequestException.class, () -> registry.renew("agent-1", "alice", 10));
    }

    @Test
    void renewOfAnExpiredRegistrationIsAConflict() {
        registry.register("agent-1", "alice", "Ticket triage", "dev", 30);

        assertThrows(ConflictException.class,
                () -> registryAt("2026-02-05T10:00:00Z").renew("agent-1", "alice", 30));
    }

    @Test
    void renewOfASuspendedAgentIsAConflict() {
        registry.register("agent-1", "alice", "Ticket triage", "dev", 30);
        AgentRecord stored = repository.findById("agent-1").orElseThrow();
        stored.changeState(AgentState.SUSPENDED, Instant.parse("2026-01-02T10:00:00Z"));
        repository.save(stored);

        assertThrows(ConflictException.class, () -> registry.renew("agent-1", "alice", 30));
    }

    @Test
    void renewLifetimeOutsideTheAllowedRangeIsRefused() {
        registry.register("agent-1", "alice", "Ticket triage", "dev", 30);

        assertThrows(InvalidRequestException.class, () -> registry.renew("agent-1", "alice", 0));
        assertThrows(InvalidRequestException.class, () -> registry.renew("agent-1", "alice", 91));
        assertDoesNotThrow(() -> registry.renew("agent-1", "alice", 60));
    }
}