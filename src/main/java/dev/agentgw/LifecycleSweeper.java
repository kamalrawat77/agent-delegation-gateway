package dev.agentgw;

import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class LifecycleSweeper {

    private static final Logger log = LoggerFactory.getLogger(LifecycleSweeper.class);

    public record Result(int suspended, int decommissioned) { }

    private final AgentRepository repository;
    private final RevocationStore revocations;
    private final LifecycleProperties properties;
    private final Clock clock;
    private final AuditLogger audit;

    public LifecycleSweeper(AgentRepository repository, RevocationStore revocations,
                            LifecycleProperties properties, Clock clock, AuditLogger audit) {
        this.repository = repository;
        this.revocations = revocations;
        this.properties = properties;
        this.clock = clock;
        this.audit = audit;
    }

    @Scheduled(fixedDelayString = "${gateway.lifecycle.sweep-interval:PT1M}",
               initialDelayString = "${gateway.lifecycle.sweep-interval:PT1M}")
    public void scheduledSweep() {
        sweep();
    }

    public Result sweep() {
        Instant now = clock.instant();
        int suspended = 0;
        int decommissioned = 0;

        for (AgentRecord agent : repository.findByState(AgentState.ACTIVE)) {
            if (!now.isBefore(agent.getExpiresAt())
                    && suspend(agent, now, "registration expired")) {
                suspended++;
            }
        }
        for (AgentRecord agent : repository.findByState(AgentState.ORPHANED)) {
            if (!now.isBefore(agent.getStateChangedAt().plus(properties.orphanGrace()))
                    && suspend(agent, now, "orphan grace period over")) {
                suspended++;
            }
        }
        for (AgentRecord agent : repository.findByState(AgentState.SUSPENDED)) {
            if (!now.isBefore(agent.getStateChangedAt().plus(properties.decommissionAfter()))
                    && decommission(agent, now)) {
                decommissioned++;
            }
        }

        log.debug("lifecycle sweep finished: suspended={} decommissioned={}", suspended, decommissioned);
        return new Result(suspended, decommissioned);
    }

    private boolean suspend(AgentRecord agent, Instant now, String reason) {
        try {
            agent.changeState(AgentState.SUSPENDED, now);
            repository.save(agent);
        } catch (ObjectOptimisticLockingFailureException e) {
            log.warn("agent {} changed during the sweep, will retry next time", agent.getAgentId());
            return false;
        }
        revocations.revokeForLifecycle(agent.getAgentId(), now);
        audit.system("agent.suspend", reason, agent.getAgentId(),
                AuditLogger.kv("owner", agent.getOwnerSub()));
        log.info("agent {} suspended: {}", agent.getAgentId(), reason);
        return true;
    }

    private boolean decommission(AgentRecord agent, Instant now) {
        try {
            agent.changeState(AgentState.DECOMMISSIONED, now);
            repository.save(agent);
        } catch (ObjectOptimisticLockingFailureException e) {
            log.warn("agent {} changed during the sweep, will retry next time", agent.getAgentId());
            return false;
        }
        revocations.revokeForLifecycle(agent.getAgentId(), now);
        audit.system("agent.decommission", "retention period over", agent.getAgentId(),
                AuditLogger.kv("owner", agent.getOwnerSub()));
        log.info("agent {} decommissioned", agent.getAgentId());
        return true;
    }
}