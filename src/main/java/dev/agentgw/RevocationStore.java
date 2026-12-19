package dev.agentgw;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class RevocationStore {

    private final Set<String> revokedTokenIds = ConcurrentHashMap.newKeySet();
    private final Set<String> revokedAgents = ConcurrentHashMap.newKeySet();

    public void revokeToken(String tokenId) {
        revokedTokenIds.add(requireText(tokenId, "tokenId"));
    }

    public boolean isTokenRevoked(String tokenId) {
        return tokenId != null && revokedTokenIds.contains(tokenId);
    }

    public void revokeAgent(String agentId) {
        revokedAgents.add(requireText(agentId, "agentId"));
    }

    public void reinstateAgent(String agentId) {
        revokedAgents.remove(agentId);
    }

    public boolean isAgentRevoked(String agentId) {
        return agentId != null && revokedAgents.contains(agentId);
    }

    // For tests: start each test from a clean slate.
    void clear() {
        revokedTokenIds.clear();
        revokedAgents.clear();
    }

    private static String requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " is required");
        }
        return value;
    }
}