package dev.agentgw;

public enum AgentState {
    ACTIVE, ORPHANED, SUSPENDED, DECOMMISSIONED;

    public boolean canMoveTo(AgentState next) {
        return switch (this) {
            case ACTIVE -> next == ORPHANED || next == SUSPENDED;
            case ORPHANED -> next == ACTIVE || next == SUSPENDED;
            case SUSPENDED -> next == ACTIVE || next == DECOMMISSIONED;
            case DECOMMISSIONED -> false;
        };
    }
}