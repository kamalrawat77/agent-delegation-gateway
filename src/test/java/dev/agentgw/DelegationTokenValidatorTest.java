package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class DelegationTokenValidatorTest {

    private final DelegationTokenValidator validator = new DelegationTokenValidator("tickets-api");

    private static Jwt.Builder base() {
        return Jwt.withTokenValue("t")
                .header("alg", "none")
                .subject("alice")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60));
    }

    @Test
    void acceptsMatchingAudienceAndActor() {
        Jwt jwt = base().audience(List.of("tickets-api"))
                .claim("act", Map.of("sub", "agent-1")).build();

        assertFalse(validator.validate(jwt).hasErrors());
    }

    @Test
    void rejectsWrongAudience() {
        Jwt jwt = base().audience(List.of("billing-api"))
                .claim("act", Map.of("sub", "agent-1")).build();

        assertTrue(validator.validate(jwt).hasErrors());
    }

    @Test
    void rejectsMissingAudience() {
        Jwt jwt = base().claim("act", Map.of("sub", "agent-1")).build();

        assertTrue(validator.validate(jwt).hasErrors());
    }

    @Test
    void rejectsMissingActor() {
        Jwt jwt = base().audience(List.of("tickets-api")).build();

        assertTrue(validator.validate(jwt).hasErrors());
    }

    @Test
    void rejectsBlankActor() {
        Jwt jwt = base().audience(List.of("tickets-api"))
                .claim("act", Map.of("sub", " ")).build();

        assertTrue(validator.validate(jwt).hasErrors());
    }
}