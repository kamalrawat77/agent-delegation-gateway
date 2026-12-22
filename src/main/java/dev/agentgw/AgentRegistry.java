package dev.agentgw;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;

@Service
public class AgentRegistry implements AgentDirectory {

    public static final int MAX_REGISTRATION_DAYS = 90;
    private static final Set<String> ENVIRONMENTS = Set.of("dev", "test", "prod");

    private final AgentRepository repository;
    private final PolicyStore policies;
    private final Clock clock;

    public AgentRegistry(AgentRepository repository, PolicyStore policies, Clock clock) {
        this.repository = repository;
        this.policies = policies;
        this.clock = clock;
    }

    public AgentRecord register(String agentId, String ownerSub, String purpose,
                                String environment, int ttlDays) {
        if (environment == null || !ENVIRONMENTS.contains(environment)) {
            throw new InvalidRequestException("environment must be one of dev, test, prod");
        }
        requireValidDays(ttlDays);
        if (policies.find(agentId).isEmpty()) {
            throw new InvalidRequestException("no policy exists for this agent");
        }
        if (repository.existsById(agentId)) {
            throw new ConflictException("agent is already registered");
        }

        Instant now = clock.instant();
        AgentRecord record = new AgentRecord(agentId, ownerSub, purpose, environment,
                now, now.plus(Duration.ofDays(ttlDays)));
        try {
            return repository.save(record);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("agent is already registered");   // lost a race
        }
    }

    public AgentRecord renew(String agentId, String ownerSub, int ttlDays) {
        requireValidDays(ttlDays);
        AgentRecord agent = repository.findById(agentId)
                .filter(r -> r.getOwnerSub().equals(ownerSub))
                .orElseThrow(() -> new NotFoundException("agent not found"));

        Instant now = clock.instant();
        if (agent.getState() != AgentState.ACTIVE) {
            throw new ConflictException("only active agents can be renewed");
        }
        if (!now.isBefore(agent.getExpiresAt())) {
            throw new ConflictException("registration already expired");
        }
        Instant newExpiry = now.plus(Duration.ofDays(ttlDays));
        if (!newExpiry.isAfter(agent.getExpiresAt())) {
            throw new InvalidRequestException("renewal must extend the registration");
        }

        agent.extendTo(newExpiry);
        try {
            return repository.save(agent);
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new ConflictException("agent was modified at the same time, please retry");
        }
    }

    @Override
    public Optional<AgentRecord> find(String agentId) {
        return repository.findById(agentId);
    }

    public List<AgentRecord> listByOwner(String ownerSub) {
        return repository.findByOwnerSub(ownerSub);
    }

    private static void requireValidDays(int ttlDays) {
        if (ttlDays < 1 || ttlDays > MAX_REGISTRATION_DAYS) {
            throw new InvalidRequestException(
                    "ttlDays must be between 1 and " + MAX_REGISTRATION_DAYS);
        }
    }
}