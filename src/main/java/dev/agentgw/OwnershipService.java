package dev.agentgw;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class OwnershipService {

    private static final Logger log = LoggerFactory.getLogger(OwnershipService.class);

    public record LeaverResult(int orphaned, int alreadyHandled, List<String> orphanedAgents) { }

    private final AgentRepository repository;
    private final RevocationStore revocations;
    private final Clock clock;

    public OwnershipService(AgentRepository repository, RevocationStore revocations, Clock clock) {
        this.repository = repository;
        this.revocations = revocations;
        this.clock = clock;
    }

    // Leaver: orphan every active agent of this owner and kill its live tokens.
    // Safe to run twice: agents that are no longer ACTIVE are left alone.
    public LeaverResult ownerLeft(String ownerSub) {
        if (ownerSub == null || ownerSub.isBlank()) {
            throw new InvalidRequestException("ownerSub is required");
        }
        Instant now = clock.instant();
        int orphaned = 0;
        int alreadyHandled = 0;
        List<String> orphanedAgents = new ArrayList<>();

        for (AgentRecord agent : repository.findByOwnerSub(ownerSub)) {
            if (agent.getState() != AgentState.ACTIVE) {
                alreadyHandled++;
                continue;
            }
            revocations.revokeForLifecycle(agent.getAgentId(), now);   // take access away first
            try {
                agent.changeState(AgentState.ORPHANED, now);
                repository.save(agent);
            } catch (ObjectOptimisticLockingFailureException e) {
                throw new ConflictException(
                        "agent " + agent.getAgentId() + " changed during processing, please retry");
            }
            orphaned++;
            orphanedAgents.add(agent.getAgentId());
            log.info("agent {} orphaned: owner left", agent.getAgentId());
        }
        return new LeaverResult(orphaned, alreadyHandled, List.copyOf(orphanedAgents));
    }

    // Mover or reclaim: give an agent to a new owner and make sure it is active.
    // A transfer never shortens a registration.
    public AgentRecord transfer(String agentId, String newOwnerSub, int ttlDays) {
        if (newOwnerSub == null || newOwnerSub.isBlank()) {
            throw new InvalidRequestException("newOwnerSub is required");
        }
        AgentRegistry.requireValidDays(ttlDays);

        AgentRecord agent = repository.findById(agentId)
                .orElseThrow(() -> new NotFoundException("agent not found"));
        if (agent.getState() == AgentState.DECOMMISSIONED) {
            throw new ConflictException("agent is decommissioned");
        }
        if (revocations.isAgentRevokedByAdmin(agentId)) {
            throw new ConflictException("agent is revoked by an administrator, reinstate it first");
        }
        if (agent.getState() == AgentState.ACTIVE && agent.getOwnerSub().equals(newOwnerSub)) {
            throw new InvalidRequestException("new owner is already the owner");
        }

        Instant now = clock.instant();
        Instant wantedExpiry = now.plus(Duration.ofDays(ttlDays));
        if (wantedExpiry.isAfter(agent.getExpiresAt())) {
            agent.extendTo(wantedExpiry);
        }
        agent.changeOwner(newOwnerSub);
        if (agent.getState() != AgentState.ACTIVE) {
            agent.changeState(AgentState.ACTIVE, now);
        }

        AgentRecord saved;
        try {
            saved = repository.save(agent);
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new ConflictException("agent changed during processing, please retry");
        }

        revocations.clearLifecycleRevocation(agentId);   // give access back last
        log.info("agent {} transferred to a new owner and is active", agentId);
        return saved;
    }
}