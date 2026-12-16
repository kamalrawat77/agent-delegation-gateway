package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class DelegateRequestTest {

    @Test
    void validRequestKeepsItsValues() {
        DelegateRequest request = new DelegateRequest("agent-1", "tickets:read");

        assertEquals("agent-1", request.agentId());
        assertEquals("tickets:read", request.scope());
    }

    @Test
    void blankAgentIdIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new DelegateRequest(" ", "tickets:read"));
    }
}
