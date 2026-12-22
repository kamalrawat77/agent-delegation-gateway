package dev.agentgw;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class RevocationStore {

    private final Set<String> revokedTokenIds = ConcurrentHashMap.newKeySet();
    private final Set<String> adminRevokedAgents = ConcurrentHashMap.newKeySet();
    private final Set<String> lifecycleRevokedAgents = ConcurrentHashMap.newKeySet();
    private final Map<String, Instant> lifecycleCutoffs = new ConcurrentHashMap<>();

    // --- single tokens ---

    public void revokeToken(String tokenId) {
        revokedTokenIds.add(requireText(tokenId, "tokenId"));
    }

    public boolean isTokenRevoked(String tokenId) {
        return tokenId != null && revokedTokenIds.contains(tokenId);
    }

    // --- administrator kill switch: a decision that can be undone ---

    public void revokeAgent(String agentId) {
        adminRevokedAgents.add(requireText(agentId, "agentId"));
    }

    public void reinstateAgent(String agentId) {
        if (agentId != null) {
            adminRevokedAgents.remove(agentId);
        }
    }

    public boolean isAgentRevokedByAdmin(String agentId) {
        return agentId != null && adminRevokedAgents.contains(agentId);
    }

    // --- lifecycle: access has ended; tokens issued before the cutoff stay dead ---

    public void revokeForLifecycle(String agentId, Instant at) {
        requireText(agentId, "agentId");
        Objects.requireNonNull(at, "at");
        lifecycleCutoffs.merge(agentId, at, (a, b) -> a.isAfter(b) ? a : b);   // keep the latest
        lifecycleRevokedAgents.add(agentId);
    }

    public void clearLifecycleRevocation(String agentId) {
        if (agentId != null) {
            lifecycleRevokedAgents.remove(agentId);   // the cutoff stays on purpose
        }
    }

    public boolean isIssuedBeforeLifecycleCutoff(String agentId, Instant issuedAt) {
        if (agentId == null) {
            return false;
        }
        Instant cutoff = lifecycleCutoffs.get(agentId);
        if (cutoff == null) {
            return false;
        }
        return issuedAt == null || !issuedAt.isAfter(cutoff);   // fail closed
    }

    // --- either source ---

    public boolean isAgentRevoked(String agentId) {
        return agentId != null
                && (adminRevokedAgents.contains(agentId) || lifecycleRevokedAgents.contains(agentId));
    }

    // For tests: start each test from a clean slate.
    void clear() {
        revokedTokenIds.clear();
        adminRevokedAgents.clear();
        lifecycleRevokedAgents.clear();
        lifecycleCutoffs.clear();
    }

    private static String requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " is required");
        }
        return value;
    }
}