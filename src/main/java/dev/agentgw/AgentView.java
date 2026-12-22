package dev.agentgw;

public record AgentView(String agentId, String owner, String purpose, String environment,
                        String state, String registeredAt, String expiresAt, String stateChangedAt) {

    public static AgentView of(AgentRecord r) {
        return new AgentView(r.getAgentId(), r.getOwnerSub(), r.getPurpose(), r.getEnvironment(),
                r.getState().name(), r.getRegisteredAt().toString(),
                r.getExpiresAt().toString(), r.getStateChangedAt().toString());
    }
}