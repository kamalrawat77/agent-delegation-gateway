package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DelegateRequestTest {

    @Test
    void validRequestKeepsItsValues() {
        DelegateRequest request = new DelegateRequest("agent-1", Set.of("tickets:read"), 300);

        assertEquals("agent-1", request.agentId());
        assertEquals(Set.of("tickets:read"), request.scopes());
        assertEquals(300, request.ttlSeconds());
    }

    @Test
    void blankAgentIdIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new DelegateRequest(" ", Set.of("tickets:read"), 300));
    }

    @Test
    void emptyScopesAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new DelegateRequest("agent-1", Set.of(), 300));
    }

    @Test
    void nonPositiveTtlIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new DelegateRequest("agent-1", Set.of("tickets:read"), 0));
    }

    @Test
    void changingTheOriginalSetDoesNotChangeTheRequest() {
        Set<String> original = new HashSet<>(Set.of("tickets:read"));
        DelegateRequest request = new DelegateRequest("agent-1", original, 300);

        original.add("tickets:delete");

        assertEquals(Set.of("tickets:read"), request.scopes());
    }
}