package dev.agentgw;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import java.io.IOException;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

// Builds tokens the way an attacker would. Test code only.
final class TokenForge {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private TokenForge() { }

    // Claims that match a real gateway token, so each attack changes only one thing.
    static JWTClaimsSet.Builder validClaims(String issuer, Instant expiresAt) {
        return new JWTClaimsSet.Builder()
                .issuer(issuer)
                .subject("alice")
                .audience(List.of("tickets-api"))
                .issueTime(new Date())
                .expirationTime(Date.from(expiresAt))
                .jwtID(UUID.randomUUID().toString())
                .claim("scope", "tickets:read")
                .claim("act", Map.of("sub", "agent-1"));
    }

    static String signedWith(RSAKey key, String keyId, JWTClaimsSet claims) throws JOSEException {
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256)
                .type(JOSEObjectType.JWT).keyID(keyId).build();
        SignedJWT jwt = new SignedJWT(header, claims);
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    // alg "none": a token with no signature at all.
    static String unsigned(JWTClaimsSet claims) {
        return new PlainJWT(claims).serialize();
    }

    // Algorithm confusion: sign with HMAC, using the victim's PUBLIC key bytes as the secret.
    static String hmacSignedWithPublicKey(RSAKey victimKey, JWTClaimsSet claims) throws JOSEException {
        byte[] secret = victimKey.toRSAPublicKey().getEncoded();
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.HS256).keyID(victimKey.getKeyID()).build();
        SignedJWT jwt = new SignedJWT(header, claims);
        jwt.sign(new MACSigner(secret));
        return jwt.serialize();
    }

    // Changes the payload but keeps the original header and signature.
    static String tamperedPayload(String token, Consumer<Map<String, Object>> edit) {
        try {
            String[] parts = token.split("\\.");
            Map<String, Object> payload = payloadOf(token);
            edit.accept(payload);
            String changed = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(MAPPER.writeValueAsBytes(payload));
            return parts[0] + "." + changed + "." + parts[2];
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static Map<String, Object> payloadOf(String token) {
        try {
            return MAPPER.readValue(Base64.getUrlDecoder().decode(token.split("\\.")[1]),
                    new TypeReference<Map<String, Object>>() { });
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static RSAKey newKey(String keyId) {
        try {
            return new RSAKeyGenerator(2048).keyID(keyId).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }
}