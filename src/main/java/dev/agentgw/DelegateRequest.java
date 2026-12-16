package dev.agentgw;

public record DelegateRequest(String agentId, String scope) {

    // Runs every time a DelegateRequest is created.
    // It acts as a gate: bad input is refused here.
    public DelegateRequest {
        if (agentId == null || agentId.isBlank()) {
            throw new IllegalArgumentException("agentId is required");
        }
    }
}
