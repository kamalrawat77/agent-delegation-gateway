package dev.agentgw;

import java.time.Instant;
import java.util.Set;

public record DelegationDecision(boolean allowed, Set<String> grantedScopes,
                                 Instant expiresAt, String reason) {

    public static DelegationDecision allow(Set<String> grantedScopes, Instant expiresAt) {
        return new DelegationDecision(true, grantedScopes, expiresAt, "granted");
    }

    public static DelegationDecision deny(String reason) {
        return new DelegationDecision(false, Set.of(), null, reason);
    }
}