package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import java.time.Instant;

class RevocationStoreTest {

    private final RevocationStore store = new RevocationStore();
    private static final Instant T = Instant.parse("2026-01-01T10:00:00Z");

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

    

    @Test
    void lifecycleRevocationBlocksTheAgentUntilCleared() {
        store.revokeForLifecycle("agent-1", T);
        assertTrue(store.isAgentRevoked("agent-1"));
        assertFalse(store.isAgentRevokedByAdmin("agent-1"));

        store.clearLifecycleRevocation("agent-1");
        assertFalse(store.isAgentRevoked("agent-1"));
    }

    @Test
    void oldTokensStayDeadAfterALifecycleRevocationIsCleared() {
        store.revokeForLifecycle("agent-1", T);
        store.clearLifecycleRevocation("agent-1");

        assertTrue(store.isIssuedBeforeLifecycleCutoff("agent-1", T.minusSeconds(1)));
        assertTrue(store.isIssuedBeforeLifecycleCutoff("agent-1", T));
        assertFalse(store.isIssuedBeforeLifecycleCutoff("agent-1", T.plusSeconds(1)));
        assertFalse(store.isIssuedBeforeLifecycleCutoff("agent-2", T.minusSeconds(1)));
    }

    @Test
    void anAdministratorReinstatementDoesNotLiftALifecycleRevocation() {
        store.revokeForLifecycle("agent-1", T);

        store.reinstateAgent("agent-1");

        assertTrue(store.isAgentRevoked("agent-1"));
    }

    @Test
    void clearingALifecycleRevocationDoesNotLiftAnAdministratorRevocation() {
        store.revokeAgent("agent-1");
        store.revokeForLifecycle("agent-1", T);

        store.clearLifecycleRevocation("agent-1");

        assertTrue(store.isAgentRevoked("agent-1"));
        assertTrue(store.isAgentRevokedByAdmin("agent-1"));
    }

    @Test
    void theLatestCutoffIsKept() {
        store.revokeForLifecycle("agent-1", T);
        store.revokeForLifecycle("agent-1", T.minusSeconds(3600));

        assertTrue(store.isIssuedBeforeLifecycleCutoff("agent-1", T));
    }
}