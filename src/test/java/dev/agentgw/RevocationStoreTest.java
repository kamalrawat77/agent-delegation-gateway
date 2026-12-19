package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RevocationStoreTest {

    private final RevocationStore store = new RevocationStore();

    @Test
    void nothingIsRevokedInitially() {
        assertFalse(store.isTokenRevoked("t-1"));
        assertFalse(store.isAgentRevoked("agent-1"));
    }

    @Test
    void revokedTokenIsReportedAndOthersAreNot() {
        store.revokeToken("t-1");

        assertTrue(store.isTokenRevoked("t-1"));
        assertFalse(store.isTokenRevoked("t-2"));
    }

    @Test
    void revokedAgentCanBeReinstated() {
        store.revokeAgent("agent-1");
        assertTrue(store.isAgentRevoked("agent-1"));

        store.reinstateAgent("agent-1");
        assertFalse(store.isAgentRevoked("agent-1"));
    }

    @Test
    void nullLookupsAreSafe() {
        assertFalse(store.isTokenRevoked(null));
        assertFalse(store.isAgentRevoked(null));
    }

    @Test
    void blankIdsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> store.revokeToken(" "));
        assertThrows(IllegalArgumentException.class, () -> store.revokeAgent(null));
    }
}