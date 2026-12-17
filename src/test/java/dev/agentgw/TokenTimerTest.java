package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class TokenTimerTest {

    // A clock frozen at a chosen moment.
    private static Clock clockAt(String time) {
        return Clock.fixed(Instant.parse(time), ZoneOffset.UTC);
    }

    @Test
    void shorterRequestedTtlIsKept() {
        TokenTimer timer = new TokenTimer(clockAt("2026-01-01T10:00:00Z"));

        Duration ttl = timer.effectiveTtl(Duration.ofMinutes(3), Duration.ofMinutes(5));

        assertEquals(Duration.ofMinutes(3), ttl);
    }

    @Test
    void longerRequestedTtlIsCappedAtPolicyMax() {
        TokenTimer timer = new TokenTimer(clockAt("2026-01-01T10:00:00Z"));

        Duration ttl = timer.effectiveTtl(Duration.ofHours(1), Duration.ofMinutes(5));

        assertEquals(Duration.ofMinutes(5), ttl);
    }

    @Test
    void expiryIsNowPlusTtl() {
        TokenTimer timer = new TokenTimer(clockAt("2026-01-01T10:00:00Z"));

        Instant expiry = timer.expiryFor(Duration.ofMinutes(5));

        assertEquals(Instant.parse("2026-01-01T10:05:00Z"), expiry);
    }

    @Test
    void notExpiredBeforeExpiryTime() {
        TokenTimer timer = new TokenTimer(clockAt("2026-01-01T10:04:00Z"));

        assertFalse(timer.isExpired(Instant.parse("2026-01-01T10:05:00Z")));
    }

    @Test
    void expiredExactlyAtExpiryTime() {
        TokenTimer timer = new TokenTimer(clockAt("2026-01-01T10:05:00Z"));

        assertTrue(timer.isExpired(Instant.parse("2026-01-01T10:05:00Z")));
    }

    @Test
    void expiredAfterExpiryTime() {
        TokenTimer timer = new TokenTimer(clockAt("2026-01-01T10:06:00Z"));

        assertTrue(timer.isExpired(Instant.parse("2026-01-01T10:05:00Z")));
    }
}