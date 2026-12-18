package dev.agentgw;

import java.util.Optional;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

@Component
public class AgentAuthenticator {

    private final JwtDecoder decoder;

    public AgentAuthenticator(JwtDecoder decoder) {
        this.decoder = decoder;
    }

    // Returns the agent's client ID if the token is valid, otherwise empty.
    public Optional<String> authenticate(String agentToken) {
        try {
            Jwt jwt = decoder.decode(agentToken);     // checks signature, issuer, expiry
            String azp = jwt.getClaimAsString("azp");
            if (azp == null || azp.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(azp);
        } catch (JwtException e) {
            return Optional.empty();                  // invalid or expired: no identity
        }
    }
}