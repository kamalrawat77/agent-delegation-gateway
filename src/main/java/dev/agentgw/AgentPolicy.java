package dev.agentgw;

import java.time.Duration;
import java.util.Set;

public record AgentPolicy(Set<String> allowedScopes, Duration maxTtl, String audience) { }