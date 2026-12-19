package dev.agentgw;

import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class PolicyStore {

    private final Map<String, AgentPolicy> policies;

    // Used by Spring: policies come from application.yml.
    @Autowired
    public PolicyStore(GatewayPolicyProperties properties) {
        this(properties.policies());
    }

    // Used by tests: build a store from a map you control.
    PolicyStore(Map<String, AgentPolicy> policies) {
        this.policies = Map.copyOf(policies);
    }

    public Optional<AgentPolicy> find(String agentId) {
        return Optional.ofNullable(policies.get(agentId));
    }
}