package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

class TokenIssuerTest {

    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private final RSAKey key = newKey("key-1");
    private final TokenIssuer issuer = new TokenIssuer(
            new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key))),
            clock, "http://gateway.test");

    private static RSAKey newKey(String kid) {
        try {
            return new RSAKeyGenerator(2048).keyID(kid).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JwtDecoder decoderFor(RSAKey key) throws JOSEException {
        return NimbusJwtDecoder.withPublicKey(key.toRSAPublicKey()).build();
    }

    @Test
    void tokenCarriesTheExpectedClaims() throws Exception {
        String token = issuer.issue("alice", "agent-1", Set.of("tickets:read"),
                "tickets-api", NOW.plusSeconds(300));

        Jwt jwt = decoderFor(key).decode(token);

        assertEquals("alice", jwt.getSubject());
        assertEquals("http://gateway.test", jwt.getIssuer().toString());
        assertEquals(List.of("tickets-api"), jwt.getAudience());
        assertEquals("tickets:read", jwt.getClaimAsString("scope"));
        assertEquals("agent-1", jwt.getClaimAsMap("act").get("sub"));
        assertEquals(NOW, jwt.getIssuedAt());
        assertEquals(NOW.plusSeconds(300), jwt.getExpiresAt());
    }

    @Test
    void scopesAreSortedAndSpaceSeparated() throws Exception {
        String token = issuer.issue("alice", "agent-1", Set.of("b:read", "a:read"),
                "tickets-api", NOW.plusSeconds(300));

        assertEquals("a:read b:read", decoderFor(key).decode(token).getClaimAsString("scope"));
    }

    @Test
    void everyTokenHasItsOwnId() throws Exception {
        Set<String> scopes = Set.of("tickets:read");
        Jwt first = decoderFor(key).decode(
                issuer.issue("alice", "agent-1", scopes, "tickets-api", NOW.plusSeconds(300)));
        Jwt second = decoderFor(key).decode(
                issuer.issue("alice", "agent-1", scopes, "tickets-api", NOW.plusSeconds(300)));

        assertNotEquals(first.getId(), second.getId());
    }

    @Test
    void headerNamesTheSigningKey() throws Exception {
        String token = issuer.issue("alice", "agent-1", Set.of("tickets:read"),
                "tickets-api", NOW.plusSeconds(300));

        assertEquals("key-1", decoderFor(key).decode(token).getHeaders().get("kid"));
    }

    @Test
    void tokenSignedByAnotherKeyIsRejected() throws Exception {
        String token = issuer.issue("alice", "agent-1", Set.of("tickets:read"),
                "tickets-api", NOW.plusSeconds(300));

        JwtDecoder attackerView = decoderFor(newKey("other-key"));

        assertThrows(JwtException.class, () -> attackerView.decode(token));
    }
}