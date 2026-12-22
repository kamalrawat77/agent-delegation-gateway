package dev.agentgw;

public record RegisterAgentRequest(String agentId, String purpose, String environment, int ttlDays) {

    public RegisterAgentRequest {
        if (agentId == null || agentId.isBlank()) {
            throw new IllegalArgumentException("agentId is required");
        }
        if (purpose == null || purpose.isBlank()) {
            throw new IllegalArgumentException("purpose is required");
        }
        if (environment == null || environment.isBlank()) {
            throw new IllegalArgumentException("environment is required");
        }
    }
}