package dev.agentgw;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "gateway.lifecycle")
public record LifecycleProperties(Duration orphanGrace, Duration decommissionAfter,
                                  Duration sweepInterval) {

    public LifecycleProperties {
        orphanGrace = positive(orphanGrace, Duration.ofDays(7), "orphanGrace");
        decommissionAfter = positive(decommissionAfter, Duration.ofDays(30), "decommissionAfter");
        sweepInterval = positive(sweepInterval, Duration.ofMinutes(1), "sweepInterval");
    }

    private static Duration positive(Duration value, Duration fallback, String name) {
        Duration result = (value == null) ? fallback : value;
        if (result.isZero() || result.isNegative()) {
            throw new IllegalArgumentException(name + " must be positive");
        }
        return result;
    }
}