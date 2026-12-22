package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class OwnershipServiceTest {

    private static final Instant T0 = Instant.parse("2026-01-01T10:00:00Z");

    @Autowired AgentRepository repository;
    @Autowired RevocationStore revocations;

    @BeforeEach
    void clean() {
        repository.deleteAll();
        revocations.clear();
    }

    private OwnershipService serviceAt(Instant at) {
        return new OwnershipService(repository, revocations, Clock.fixed(at, ZoneOffset.UTC));
    }

    private void save(String id, String owner) {
        repository.save(new AgentRecord(id, owner, "test", "dev", T0, T0.plus(Duration.ofDays(30))));
    }

    private AgentRecord load(String id) {
        return repository.findById(id).orElseThrow();
    }

    private void setState(String id, AgentState... path) {
        AgentRecord agent = load(id);
        for (AgentState state : path) {
            agent.changeState(state, T0);
        }
        repository.save(agent);
    }

    // ---- leaver ----

    @Test
    void leaverFlowOrphansTheOwnersActiveAgentsAndRevokesThem() {
        save("agent-1", "alice");
        save("agent-2", "bob");

        OwnershipService.LeaverResult result = serviceAt(T0).ownerLeft("alice");

        assertEquals(1, result.orphaned());
        assertEquals(AgentState.ORPHANED, load("agent-1").getState());
        assertEquals(T0, load("agent-1").getStateChangedAt());
        assertTrue(revocations.isAgentRevoked("agent-1"));
        assertTrue(revocations.isIssuedBeforeLifecycleCutoff("agent-1", T0.minusSeconds(1)));

        assertEquals(AgentState.ACTIVE, load("agent-2").getState());
        assertFalse(revocations.isAgentRevoked("agent-2"));
    }

    @Test
    void leaverFlowIsIdempotent() {
        save("agent-1", "alice");
        OwnershipService service = serviceAt(T0);

        service.ownerLeft("alice");
        OwnershipService.LeaverResult second = service.ownerLeft("alice");

        assertEquals(0, second.orphaned());
        assertEquals(1, second.alreadyHandled());
        assertEquals(AgentState.ORPHANED, load("agent-1").getState());
    }

    @Test
    void leaverFlowLeavesSuspendedAgentsAlone() {
        save("agent-1", "alice");
        setState("agent-1", AgentState.SUSPENDED);

        OwnershipService.LeaverResult result = serviceAt(T0).ownerLeft("alice");

        assertEquals(0, result.orphaned());
        assertEquals(1, result.alreadyHandled());
        assertEquals(AgentState.SUSPENDED, load("agent-1").getState());
    }

    @Test
    void ownerWithoutAgentsIsFine() {
        OwnershipService.LeaverResult result = serviceAt(T0).ownerLeft("nobody");

        assertEquals(0, result.orphaned());
        assertEquals(0, result.alreadyHandled());
    }

    @Test
    void blankOwnerIsRefused() {
        assertThrows(InvalidRequestException.class, () -> serviceAt(T0).ownerLeft(" "));
        assertThrows(InvalidRequestException.class, () -> serviceAt(T0).ownerLeft(null));
    }

    @Test
    void agentsOrphanedByTheLeaverFlowAreSuspendedBySweeperAfterTheGracePeriod() {
        save("agent-1", "alice");
        serviceAt(T0).ownerLeft("alice");
        LifecycleProperties properties = new LifecycleProperties(
                Duration.ofDays(7), Duration.ofDays(30), Duration.ofMinutes(1));
        Clock sixDays = Clock.fixed(T0.plus(Duration.ofDays(6)), ZoneOffset.UTC);
        Clock sevenDays = Clock.fixed(T0.plus(Duration.ofDays(7)), ZoneOffset.UTC);

        new LifecycleSweeper(repository, revocations, properties, sixDays, new AuditLogger(sixDays)).sweep();
        assertEquals(AgentState.ORPHANED, load("agent-1").getState());

        new LifecycleSweeper(repository, revocations, properties, sevenDays, new AuditLogger(sevenDays)).sweep();
        assertEquals(AgentState.SUSPENDED, load("agent-1").getState());
    }

    // ---- transfer ----

    @Test
    void transferReactivatesAnOrphanedAgentForTheNewOwner() {
        save("agent-1", "alice");
        serviceAt(T0).ownerLeft("alice");
        Instant at = T0.plusSeconds(60);

        AgentRecord moved = serviceAt(at).transfer("agent-1", "bob", 60);

        assertEquals("bob", moved.getOwnerSub());
        assertEquals(AgentState.ACTIVE, moved.getState());
        assertEquals(at.plus(Duration.ofDays(60)), moved.getExpiresAt());
        assertFalse(revocations.isAgentRevoked("agent-1"));
        assertTrue(revocations.isIssuedBeforeLifecycleCutoff("agent-1", T0.minusSeconds(1)));   // old tokens stay dead
        assertFalse(revocations.isIssuedBeforeLifecycleCutoff("agent-1", at.plusSeconds(1)));   // new tokens work
    }

    @Test
    void transferOfAnActiveAgentChangesTheOwnerAndNeverShortensTheRegistration() {
        save("agent-1", "alice");

        AgentRecord moved = serviceAt(T0).transfer("agent-1", "bob", 1);

        assertEquals("bob", moved.getOwnerSub());
        assertEquals(AgentState.ACTIVE, moved.getState());
        assertEquals(T0.plus(Duration.ofDays(30)), moved.getExpiresAt());
        assertFalse(revocations.isAgentRevoked("agent-1"));
    }

    @Test
    void transferToTheCurrentOwnerOfAnActiveAgentIsRefused() {
        save("agent-1", "alice");

        assertThrows(InvalidRequestException.class, () -> serviceAt(T0).transfer("agent-1", "alice", 30));
        assertEquals("alice", load("agent-1").getOwnerSub());
    }

    @Test
    void transferRevivesAnExpiredSuspendedAgentWithAFreshRegistration() {
        save("agent-1", "alice");
        Instant suspendedAt = T0.plus(Duration.ofDays(31));
        AgentRecord agent = load("agent-1");
        agent.changeState(AgentState.SUSPENDED, suspendedAt);
        repository.save(agent);
        revocations.revokeForLifecycle("agent-1", suspendedAt);
        Instant at = T0.plus(Duration.ofDays(32));

        AgentRecord revived = serviceAt(at).transfer("agent-1", "alice", 10);

        assertEquals(AgentState.ACTIVE, revived.getState());
        assertEquals(at.plus(Duration.ofDays(10)), revived.getExpiresAt());
        assertFalse(revocations.isAgentRevoked("agent-1"));
    }

    @Test
    void transferOfADecommissionedAgentIsAConflict() {
        save("agent-1", "alice");
        setState("agent-1", AgentState.SUSPENDED, AgentState.DECOMMISSIONED);

        assertThrows(ConflictException.class, () -> serviceAt(T0).transfer("agent-1", "bob", 30));
        assertEquals(AgentState.DECOMMISSIONED, load("agent-1").getState());
    }

    @Test
    void transferOfAnAdministratorRevokedAgentIsAConflictAndChangesNothing() {
        save("agent-1", "alice");
        serviceAt(T0).ownerLeft("alice");
        revocations.revokeAgent("agent-1");

        assertThrows(ConflictException.class, () -> serviceAt(T0).transfer("agent-1", "bob", 30));

        assertEquals("alice", load("agent-1").getOwnerSub());
        assertEquals(AgentState.ORPHANED, load("agent-1").getState());
        assertTrue(revocations.isAgentRevokedByAdmin("agent-1"));
    }

    @Test
    void transferOfAnUnknownAgentIsNotFound() {
        assertThrows(NotFoundException.class, () -> serviceAt(T0).transfer("agent-404", "bob", 30));
    }

    @Test
    void transferInputsAreValidated() {
        save("agent-1", "alice");

        assertThrows(InvalidRequestException.class, () -> serviceAt(T0).transfer("agent-1", " ", 30));
        assertThrows(InvalidRequestException.class, () -> serviceAt(T0).transfer("agent-1", "bob", 0));
        assertThrows(InvalidRequestException.class, () -> serviceAt(T0).transfer("agent-1", "bob", 91));
        assertEquals("alice", load("agent-1").getOwnerSub());
    }
}