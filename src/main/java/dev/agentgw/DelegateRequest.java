package dev.agentgw;

import java.util.Set;

public record DelegateRequest(String agentId, Set<String> scopes, long ttlSeconds) {

    public DelegateRequest {
        if (agentId == null || agentId.isBlank()) {
            throw new IllegalArgumentException("agentId is required");
        }
        if (scopes == null || scopes.isEmpty()) {
            throw new IllegalArgumentException("at least one scope is required");
        }
        if (ttlSeconds <= 0) {
            throw new IllegalArgumentException("ttlSeconds must be positive");
        }
        scopes = Set.copyOf(scopes);   // private immutable copy
    }
}