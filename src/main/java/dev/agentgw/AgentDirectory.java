package dev.agentgw;

import java.util.Optional;

@FunctionalInterface
public interface AgentDirectory {

    Optional<AgentRecord> find(String agentId);
}