package dev.agentgw;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

@Component
public class TokenIssuer {

    public record Issued(String token, String id) { }

    private final JwtEncoder encoder;
    private final Clock clock;
    private final String issuer;

    public TokenIssuer(JwtEncoder encoder, Clock clock, @Value("${gateway.issuer}") String issuer) {
        this.encoder = encoder;
        this.clock = clock;
        this.issuer = issuer;
    }

    public String issue(String user, String agent, Set<String> scopes,
                        String audience, Instant expiresAt) {
        return issueWithId(user, agent, scopes, audience, expiresAt).token();
    }

    public Issued issueWithId(String user, String agent, Set<String> scopes,
                              String audience, Instant expiresAt) {
        String id = UUID.randomUUID().toString();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(user)
                .audience(List.of(audience))
                .issuedAt(clock.instant())
                .expiresAt(expiresAt)
                .id(id)
                .claim("scope", String.join(" ", new TreeSet<>(scopes)))
                .claim("act", Map.of("sub", agent))
                .build();

        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new Issued(token, id);
    }
}