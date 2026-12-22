package dev.agentgw;

import java.util.List;
import java.util.Map;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

public class DelegationTokenValidator implements OAuth2TokenValidator<Jwt> {

    private final String expectedAudience;
    private final RevocationStore revocations;

    public DelegationTokenValidator(String expectedAudience, RevocationStore revocations) {
        this.expectedAudience = expectedAudience;
        this.revocations = revocations;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        List<String> audience = jwt.getAudience();
        if (audience == null || !audience.contains(expectedAudience)) {
            return failure("token audience does not match this API");
        }

        Map<String, Object> act = jwt.getClaimAsMap("act");
        Object actor = (act == null) ? null : act.get("sub");
        if (actor == null || actor.toString().isBlank()) {
            return failure("token has no actor");
        }

        if (revocations.isTokenRevoked(jwt.getId())) {
            return failure("token has been revoked");
        }
        if (revocations.isAgentRevoked(actor.toString())) {
            return failure("agent has been revoked");
        }
        if (revocations.isIssuedBeforeLifecycleCutoff(actor.toString(), jwt.getIssuedAt())) {
            return failure("token was issued before the agent's access ended");
        }
        return OAuth2TokenValidatorResult.success();
    }

    private static OAuth2TokenValidatorResult failure(String description) {
        return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", description, null));
    }
}