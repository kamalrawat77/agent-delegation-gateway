package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

class ScopeNarrowerTest {

    @Test
    void allRequestedScopesAllowedAreGranted() {
        Set<String> result = ScopeNarrower.narrow(
                Set.of("tickets:read", "tickets:comment"),
                Set.of("tickets:read", "tickets:comment"));

        assertEquals(Set.of("tickets:read", "tickets:comment"), result);
    }

    @Test
    void onlyAllowedScopesAreGranted() {
        Set<String> result = ScopeNarrower.narrow(
                Set.of("tickets:read", "tickets:delete"),
                Set.of("tickets:read"));

        assertEquals(Set.of("tickets:read"), result);
    }

    @Test
    void nothingAllowedGivesEmptyResult() {
        Set<String> result = ScopeNarrower.narrow(
                Set.of("tickets:delete"),
                Set.of("tickets:read"));

        assertTrue(result.isEmpty());
    }

    @Test
    void emptyRequestGivesEmptyResult() {
        Set<String> result = ScopeNarrower.narrow(Set.of(), Set.of("tickets:read"));

        assertTrue(result.isEmpty());
    }
}