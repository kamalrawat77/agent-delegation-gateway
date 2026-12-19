package dev.agentgw;

import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "gateway")
public record GatewayPolicyProperties(Map<String, AgentPolicy> policies) {

    public GatewayPolicyProperties {
        policies = (policies == null) ? Map.of() : Map.copyOf(policies);
    }
}