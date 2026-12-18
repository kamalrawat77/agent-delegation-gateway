package dev.agentgw;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
public class PolicyStore {

    // Hard-coded for now. In week 3 this moves to a YAML file.
    private final Map<String, AgentPolicy> policies = Map.of(
            "agent-1", new AgentPolicy(
                Set.of("tickets:read", "tickets:comment"),
                Duration.ofMinutes(5),
                "tickets-api"));

    public Optional<AgentPolicy> find(String agentId) {
        return Optional.ofNullable(policies.get(agentId));
    }
}