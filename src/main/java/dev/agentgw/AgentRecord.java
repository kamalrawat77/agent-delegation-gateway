package dev.agentgw;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "agents")
public class AgentRecord {

    @Id
    private String agentId;

    @Version
    private Long version;

    @Column(nullable = false)
    private String ownerSub;

    @Column(nullable = false)
    private String purpose;

    @Column(nullable = false)
    private String environment;

    @Column(nullable = false)
    private Instant registeredAt;

    @Column(nullable = false)
    private Instant expiresAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AgentState state;

    @Column(nullable = false)
    private Instant stateChangedAt;

    protected AgentRecord() { }   // required by JPA

    public AgentRecord(String agentId, String ownerSub, String purpose, String environment,
                       Instant registeredAt, Instant expiresAt) {
        this.agentId = requireText(agentId, "agentId");
        this.ownerSub = requireText(ownerSub, "ownerSub");
        this.purpose = requireText(purpose, "purpose");
        this.environment = requireText(environment, "environment");
        this.registeredAt = Objects.requireNonNull(registeredAt, "registeredAt");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
        if (!expiresAt.isAfter(registeredAt)) {
            throw new IllegalArgumentException("expiresAt must be after registeredAt");
        }
        this.state = AgentState.ACTIVE;
        this.stateChangedAt = registeredAt;
    }

    public String getAgentId() { return agentId; }
    public String getOwnerSub() { return ownerSub; }
    public String getPurpose() { return purpose; }
    public String getEnvironment() { return environment; }
    public Instant getRegisteredAt() { return registeredAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public AgentState getState() { return state; }
    public Instant getStateChangedAt() { return stateChangedAt; }

    public void changeState(AgentState newState, Instant at) {
        Objects.requireNonNull(newState, "newState");
        Objects.requireNonNull(at, "at");
        if (!state.canMoveTo(newState)) {
            throw new IllegalStateException("cannot move agent from " + state + " to " + newState);
        }
        this.state = newState;
        this.stateChangedAt = at;
    }

    public void extendTo(Instant newExpiresAt) {
        Objects.requireNonNull(newExpiresAt, "newExpiresAt");
        if (!newExpiresAt.isAfter(this.expiresAt)) {
            throw new IllegalArgumentException("new expiry must be later than the current one");
        }
        this.expiresAt = newExpiresAt;
    }

    public void changeOwner(String newOwnerSub) {
        this.ownerSub = requireText(newOwnerSub, "ownerSub");
    }

    private static String requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " is required");
        }
        return value;
    }
}