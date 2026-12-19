package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class PolicyConfigTest {

    @Autowired
    PolicyStore store;

    @Test
    void agent1PolicyIsLoadedFromYaml() {
        AgentPolicy policy = store.find("agent-1").orElseThrow();

        assertEquals(Set.of("tickets:read", "tickets:comment"), policy.allowedScopes());
        assertEquals(Duration.ofMinutes(5), policy.maxTtl());
        assertEquals("tickets-api", policy.audience());
    }

    @Test
    void agent2PolicyIsReadOnlyWithShorterTtl() {
        AgentPolicy policy = store.find("agent-2").orElseThrow();

        assertEquals(Set.of("tickets:read"), policy.allowedScopes());
        assertEquals(Duration.ofMinutes(2), policy.maxTtl());
    }

    @Test
    void agentWithoutAnEntryHasNoPolicy() {
        assertTrue(store.find("agent-404").isEmpty());
    }
}