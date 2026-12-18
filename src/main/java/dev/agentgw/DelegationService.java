package dev.agentgw;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class DelegationService {

    private final PolicyStore policyStore;
    private final TokenTimer timer;

    public DelegationService(PolicyStore policyStore, TokenTimer timer) {
        this.policyStore = policyStore;
        this.timer = timer;
    }

    public DelegationDecision decide(DelegateRequest request) {
        Optional<AgentPolicy> found = policyStore.find(request.agentId());
        if (found.isEmpty()) {
            return DelegationDecision.deny("unknown agent");
        }
        AgentPolicy policy = found.get();

        Set<String> granted = ScopeNarrower.narrow(request.scopes(), policy.allowedScopes());
        if (granted.isEmpty()) {
            return DelegationDecision.deny("no requested scope is allowed");
        }

        Duration ttl = timer.effectiveTtl(Duration.ofSeconds(request.ttlSeconds()), policy.maxTtl());
        Instant expiresAt = timer.expiryFor(ttl);
        return DelegationDecision.allow(granted, expiresAt, policy.audience());
    }
}