package dev.agentgw;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgentRepository extends JpaRepository<AgentRecord, String> {

    List<AgentRecord> findByOwnerSub(String ownerSub);

    List<AgentRecord> findByState(AgentState state);
}