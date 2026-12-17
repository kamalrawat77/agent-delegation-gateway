package dev.agentgw;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class TokenTimer {

    private final Clock clock;

    public TokenTimer(Clock clock){
        this.clock = clock;
    }

    // The token lasts the smaller of "requested" and "maxAllowed".
    public Duration effectiveTtl(Duration requested, Duration maxAllowed){
        if(requested.compareTo(maxAllowed) <= 0){
            return requested;
        }
        return maxAllowed;
    }

    // Expiry time = now + ttl.
    public Instant expiryFor(Duration ttl) {
        return clock.instant().plus(ttl);
    }

    // Expired when now is at or after the expiry time.
    public boolean isExpired(Instant expiresAt) {
        return !clock.instant().isBefore(expiresAt);
    }
}