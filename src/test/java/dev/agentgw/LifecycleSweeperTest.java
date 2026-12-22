package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static dev.agentgw.AuditCapture.details;
import java.util.Map;

@SpringBootTest
class LifecycleSweeperTest {

    private static final Instant T0 = Instant.parse("2026-01-01T10:00:00Z");

    @Autowired AgentRepository repository;
    @Autowired RevocationStore revocations;

    @BeforeEach
    void clean() {
        repository.deleteAll();
        revocations.clear();
    }

    private LifecycleSweeper sweeperAt(Instant at) {
        LifecycleProperties properties = new LifecycleProperties(
                Duration.ofDays(7), Duration.ofDays(30), Duration.ofMinutes(1));
        Clock fixed = Clock.fixed(at, ZoneOffset.UTC);
        return new LifecycleSweeper(repository, revocations, properties, fixed, new AuditLogger(fixed));
    }

    private AgentRecord newAgent() {
        // registered at T0, registration expires 30 days later
        return new AgentRecord("agent-1", "alice", "test", "dev", T0, T0.plus(Duration.ofDays(30)));
    }

    private AgentState stateOf() {
        return repository.findById("agent-1").orElseThrow().getState();
    }

    @Test
    void activeAgentBeforeExpiryIsLeftAlone() {
        repository.save(newAgent());

        LifecycleSweeper.Result result = sweeperAt(T0.plus(Duration.ofDays(29))).sweep();

        assertEquals(0, result.suspended());
        assertEquals(AgentState.ACTIVE, stateOf());
        assertFalse(revocations.isAgentRevoked("agent-1"));
    }

    @Test
    void expiredAgentIsSuspendedAndItsTokensAreRevoked() {
        repository.save(newAgent());

        LifecycleSweeper.Result result = sweeperAt(T0.plus(Duration.ofDays(30))).sweep();

        assertEquals(1, result.suspended());
        assertEquals(AgentState.SUSPENDED, stateOf());
        assertTrue(revocations.isAgentRevoked("agent-1"));
        assertTrue(revocations.isIssuedBeforeLifecycleCutoff("agent-1", T0.plus(Duration.ofDays(29))));
    }

    @Test
    void orphanedAgentWithinTheGracePeriodIsLeftAlone() {
        AgentRecord agent = newAgent();
        agent.changeState(AgentState.ORPHANED, T0);
        repository.save(agent);

        LifecycleSweeper.Result result = sweeperAt(T0.plus(Duration.ofDays(6))).sweep();

        assertEquals(0, result.suspended());
        assertEquals(AgentState.ORPHANED, stateOf());
    }

    @Test
    void orphanedAgentAfterTheGracePeriodIsSuspended() {
        AgentRecord agent = newAgent();
        agent.changeState(AgentState.ORPHANED, T0);
        repository.save(agent);

        LifecycleSweeper.Result result = sweeperAt(T0.plus(Duration.ofDays(7))).sweep();

        assertEquals(1, result.suspended());
        assertEquals(AgentState.SUSPENDED, stateOf());
        assertTrue(revocations.isAgentRevoked("agent-1"));
    }

    @Test
    void suspendedAgentIsDecommissionedOnlyAfterTheRetentionPeriod() {
        AgentRecord agent = newAgent();
        agent.changeState(AgentState.SUSPENDED, T0);
        repository.save(agent);

        sweeperAt(T0.plus(Duration.ofDays(29))).sweep();
        assertEquals(AgentState.SUSPENDED, stateOf());

        LifecycleSweeper.Result result = sweeperAt(T0.plus(Duration.ofDays(30))).sweep();
        assertEquals(1, result.decommissioned());
        assertEquals(AgentState.DECOMMISSIONED, stateOf());
    }

    @Test
    void anAgentCannotSkipTheSuspensionPeriodEvenIfTheSweeperWasDown() {
        repository.save(newAgent());
        Instant muchLater = T0.plus(Duration.ofDays(365));

        LifecycleSweeper.Result first = sweeperAt(muchLater).sweep();
        assertEquals(1, first.suspended());
        assertEquals(0, first.decommissioned());
        assertEquals(AgentState.SUSPENDED, stateOf());

        sweeperAt(muchLater.plus(Duration.ofDays(29))).sweep();
        assertEquals(AgentState.SUSPENDED, stateOf());

        sweeperAt(muchLater.plus(Duration.ofDays(30))).sweep();
        assertEquals(AgentState.DECOMMISSIONED, stateOf());
    }

    @Test
    void sweepingAgainChangesNothing() {
        repository.save(newAgent());
        LifecycleSweeper sweeper = sweeperAt(T0.plus(Duration.ofDays(31)));

        sweeper.sweep();
        LifecycleSweeper.Result second = sweeper.sweep();

        assertEquals(0, second.suspended());
        assertEquals(0, second.decommissioned());
        assertEquals(AgentState.SUSPENDED, stateOf());
    }

    @Test
    void decommissionedAgentStaysDecommissioned() {
        AgentRecord agent = newAgent();
        agent.changeState(AgentState.SUSPENDED, T0);
        agent.changeState(AgentState.DECOMMISSIONED, T0);
        repository.save(agent);

        LifecycleSweeper.Result result = sweeperAt(T0.plus(Duration.ofDays(500))).sweep();

        assertEquals(0, result.suspended());
        assertEquals(0, result.decommissioned());
        assertEquals(AgentState.DECOMMISSIONED, stateOf());
    }

    @Test
    void suspensionsAndDecommissionsAreAudited() {
        repository.save(newAgent());
        Instant suspendTime = T0.plus(Duration.ofDays(30));
        Instant decommissionTime = suspendTime.plus(Duration.ofDays(30));
        AuditCapture capture = new AuditCapture();
        try {
            sweeperAt(suspendTime).sweep();
            Map<String, Object> suspended = capture.only("agent.suspend");
            assertEquals("ok", suspended.get("outcome"));
            assertEquals("system", suspended.get("user"));
            assertEquals("agent-1", suspended.get("agent"));
            assertEquals("registration expired", suspended.get("reason"));
            assertEquals(suspendTime.toString(), suspended.get("ts"));
            assertEquals("alice", details(suspended).get("owner"));

            sweeperAt(decommissionTime).sweep();
            Map<String, Object> gone = capture.only("agent.decommission");
            assertEquals("retention period over", gone.get("reason"));
        } finally {
            capture.close();
        }
    }
}