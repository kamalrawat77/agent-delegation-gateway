package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AgentRecordTest {

    private static final Instant T0 = Instant.parse("2026-01-01T10:00:00Z");

    private static AgentRecord agent() {
        return new AgentRecord("agent-1", "alice", "test", "dev", T0, T0.plus(Duration.ofDays(30)));
    }

    @Test
    void newAgentIsActive() {
        assertEquals(AgentState.ACTIVE, agent().getState());
    }

    @Test
    void legalMovesAreAccepted() {
        assertTrue(AgentState.ACTIVE.canMoveTo(AgentState.ORPHANED));
        assertTrue(AgentState.ACTIVE.canMoveTo(AgentState.SUSPENDED));
        assertTrue(AgentState.ORPHANED.canMoveTo(AgentState.SUSPENDED));
        assertTrue(AgentState.SUSPENDED.canMoveTo(AgentState.DECOMMISSIONED));
        assertTrue(AgentState.SUSPENDED.canMoveTo(AgentState.ACTIVE));
    }

    @Test
    void illegalMovesAreRefused() {
        assertFalse(AgentState.ACTIVE.canMoveTo(AgentState.DECOMMISSIONED));
        assertFalse(AgentState.ORPHANED.canMoveTo(AgentState.DECOMMISSIONED));
        assertFalse(AgentState.ACTIVE.canMoveTo(AgentState.ACTIVE));
    }

    @Test
    void cannotSkipTheSuspensionPeriod() {
        AgentRecord agent = agent();

        assertThrows(IllegalStateException.class,
                () -> agent.changeState(AgentState.DECOMMISSIONED, T0));
        assertEquals(AgentState.ACTIVE, agent.getState());
    }

    @Test
    void decommissionedIsTerminal() {
        AgentRecord agent = agent();
        agent.changeState(AgentState.SUSPENDED, T0);
        agent.changeState(AgentState.DECOMMISSIONED, T0);

        assertThrows(IllegalStateException.class, () -> agent.changeState(AgentState.ACTIVE, T0));
        assertEquals(AgentState.DECOMMISSIONED, agent.getState());
    }

    @Test
    void stateChangeRecordsTheTime() {
        AgentRecord agent = agent();
        Instant later = T0.plusSeconds(3600);

        agent.changeState(AgentState.ORPHANED, later);

        assertEquals(later, agent.getStateChangedAt());
    }

    @Test
    void extendMovesTheExpiryForwardOnly() {
        AgentRecord agent = agent();
        Instant later = T0.plus(Duration.ofDays(60));

        agent.extendTo(later);
        assertEquals(later, agent.getExpiresAt());

        assertThrows(IllegalArgumentException.class, () -> agent.extendTo(T0.plus(Duration.ofDays(10))));
        assertEquals(later, agent.getExpiresAt());
    }

    @Test
    void changeOwnerReplacesTheOwner() {
        AgentRecord agent = agent();

        agent.changeOwner("bob");

        assertEquals("bob", agent.getOwnerSub());
    }

    @Test
    void changeOwnerRefusesABlankOwner() {
        AgentRecord agent = agent();

        assertThrows(IllegalArgumentException.class, () -> agent.changeOwner(" "));
        assertEquals("alice", agent.getOwnerSub());
    }
}