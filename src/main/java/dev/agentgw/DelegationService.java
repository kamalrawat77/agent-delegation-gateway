package dev.agentgw;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class DelegationService {

    private final PolicyStore policyStore;
    private final AgentDirectory directory;
    private final TokenTimer timer;

    public DelegationService(PolicyStore policyStore, AgentDirectory directory, TokenTimer timer) {
        this.policyStore = policyStore;
        this.directory = directory;
        this.timer = timer;
    }

    public DelegationDecision decide(DelegateRequest request) {
        Optional<AgentPolicy> found = policyStore.find(request.agentId());
        if (found.isEmpty()) {
            return DelegationDecision.deny("unknown agent");
        }
        AgentPolicy policy = found.get();

        Optional<AgentRecord> registered = directory.find(request.agentId());
        if (registered.isEmpty()) {
            return DelegationDecision.deny("agent not registered");
        }
        AgentRecord agent = registered.get();
        if (agent.getState() != AgentState.ACTIVE) {
            return DelegationDecision.deny("agent is not active");
        }
        if (timer.isExpired(agent.getExpiresAt())) {
            return DelegationDecision.deny("agent registration expired");
        }

        Set<String> granted = ScopeNarrower.narrow(request.scopes(), policy.allowedScopes());
        if (granted.isEmpty()) {
            return DelegationDecision.deny("no requested scope is allowed");
        }

        Duration ttl = timer.effectiveTtl(Duration.ofSeconds(request.ttlSeconds()), policy.maxTtl());
        Instant expiresAt = timer.expiryFor(ttl);
        return DelegationDecision.allow(granted, expiresAt, policy.audience());
    }
}