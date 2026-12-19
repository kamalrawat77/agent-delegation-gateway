package dev.agentgw;

import java.time.Duration;
import java.util.Set;

public record AgentPolicy(Set<String> allowedScopes, Duration maxTtl, String audience) {

    public AgentPolicy {
        if (allowedScopes == null || allowedScopes.isEmpty()) {
            throw new IllegalArgumentException("allowedScopes must not be empty");
        }
        if (maxTtl == null || maxTtl.isZero() || maxTtl.isNegative()) {
            throw new IllegalArgumentException("maxTtl must be positive");
        }
        if (audience == null || audience.isBlank()) {
            throw new IllegalArgumentException("audience is required");
        }
        allowedScopes = Set.copyOf(allowedScopes);
    }
}