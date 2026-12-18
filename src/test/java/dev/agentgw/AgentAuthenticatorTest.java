package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

class AgentAuthenticatorTest {

    private final JwtDecoder decoder = mock(JwtDecoder.class);    // a fake decoder
    private final AgentAuthenticator authenticator = new AgentAuthenticator(decoder);

    private static Jwt jwtWith(String claimName, String claimValue) {
        return Jwt.withTokenValue("t")
                .header("alg", "none")
                .claim(claimName, claimValue)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();
    }

    @Test
    void validTokenReturnsTheAgentClientId() {
        when(decoder.decode("good")).thenReturn(jwtWith("azp", "agent-1"));

        assertEquals(Optional.of("agent-1"), authenticator.authenticate("good"));
    }

    @Test
    void invalidTokenGivesNoIdentity() {
        when(decoder.decode("bad")).thenThrow(new BadJwtException("bad signature"));

        assertTrue(authenticator.authenticate("bad").isEmpty());
    }

    @Test
    void tokenWithoutAzpGivesNoIdentity() {
        when(decoder.decode("no-azp")).thenReturn(jwtWith("sub", "someone"));

        assertTrue(authenticator.authenticate("no-azp").isEmpty());
    }
}