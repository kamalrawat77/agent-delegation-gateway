package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class DelegationTokenValidatorTest {

    private final RevocationStore revocations = new RevocationStore();
    private final DelegationTokenValidator validator =
            new DelegationTokenValidator("tickets-api", revocations);

    private static Jwt.Builder base() {
        return Jwt.withTokenValue("t")
                .header("alg", "none")
                .subject("alice")
                .jti("jti-1")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60));
    }

    private static Jwt good() {
        return base().audience(List.of("tickets-api"))
                .claim("act", Map.of("sub", "agent-1")).build();
    }

    @Test
    void acceptsMatchingAudienceAndActor() {
        assertFalse(validator.validate(good()).hasErrors());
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

    @Test
    void rejectsRevokedTokenId() {
        revocations.revokeToken("jti-1");

        assertTrue(validator.validate(good()).hasErrors());
    }

    @Test
    void otherTokensOfTheSameAgentStillPassWhenOneIsRevoked() {
        revocations.revokeToken("some-other-jti");

        assertFalse(validator.validate(good()).hasErrors());
    }

    @Test
    void rejectsTokensOfARevokedAgent() {
        revocations.revokeAgent("agent-1");

        assertTrue(validator.validate(good()).hasErrors());
    }

    @Test
    void rejectsTokensIssuedBeforeALifecycleCutoffEvenAfterItIsCleared() {
        revocations.revokeForLifecycle("agent-1", Instant.now().plusSeconds(10));
        revocations.clearLifecycleRevocation("agent-1");

        assertTrue(validator.validate(good()).hasErrors());
    }

    @Test
    void acceptsTokensIssuedAfterTheCutoff() {
        revocations.revokeForLifecycle("agent-1", Instant.now().minusSeconds(60));
        revocations.clearLifecycleRevocation("agent-1");

        assertFalse(validator.validate(good()).hasErrors());
    }

    @Test
    void aCutoffForAnotherAgentDoesNotApply() {
        revocations.revokeForLifecycle("agent-2", Instant.now().plusSeconds(10));

        assertFalse(validator.validate(good()).hasErrors());
    }
}