package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class PolicyBindingTest {

    private static GatewayPolicyProperties bind(Map<String, Object> settings) {
        Binder binder = new Binder(new MapConfigurationPropertySource(settings));
        return binder.bind("gateway", GatewayPolicyProperties.class).get();
    }

    @Test
    void validSettingsBindIntoPolicies() {
        GatewayPolicyProperties props = bind(Map.of(
                "gateway.policies.agent-9.allowed-scopes[0]", "docs:read",
                "gateway.policies.agent-9.max-ttl", "90s",
                "gateway.policies.agent-9.audience", "docs-api"));

        AgentPolicy policy = props.policies().get("agent-9");
        assertEquals(Set.of("docs:read"), policy.allowedScopes());
        assertEquals(Duration.ofSeconds(90), policy.maxTtl());
        assertEquals("docs-api", policy.audience());
    }

    @Test
    void zeroTtlIsRefused() {
        assertThrows(RuntimeException.class, () -> bind(Map.of(
                "gateway.policies.bad.allowed-scopes[0]", "docs:read",
                "gateway.policies.bad.max-ttl", "0s",
                "gateway.policies.bad.audience", "docs-api")));
    }

    @Test
    void missingScopesAreRefused() {
        assertThrows(RuntimeException.class, () -> bind(Map.of(
                "gateway.policies.bad.max-ttl", "5m",
                "gateway.policies.bad.audience", "docs-api")));
    }

    @Test
    void missingAudienceIsRefused() {
        assertThrows(RuntimeException.class, () -> bind(Map.of(
                "gateway.policies.bad.allowed-scopes[0]", "docs:read",
                "gateway.policies.bad.max-ttl", "5m")));
    }

    @Test
    void noPoliciesAtAllMeansEmptyMap() {
        Binder binder = new Binder(new MapConfigurationPropertySource(Map.of("unrelated", "x")));

        GatewayPolicyProperties props =
                binder.bindOrCreate("gateway", GatewayPolicyProperties.class);

        assertTrue(props.policies().isEmpty());
    }
}