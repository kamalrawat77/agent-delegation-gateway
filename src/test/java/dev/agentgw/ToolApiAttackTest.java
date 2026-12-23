package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jose.jwk.RSAKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
class ToolApiAttackTest {

    @Autowired MockMvc mvc;
    @Autowired RSAKey gatewaySigningKey;
    @Autowired RevocationStore revocations;
    @Autowired TokenIssuer issuer;
    @Value("${gateway.issuer}") String gatewayIssuer;

    private AuditCapture capture;

    @BeforeEach
    void setUp() {
        revocations.clear();
        capture = new AuditCapture();
    }

    @AfterEach
    void tearDown() {
        capture.close();
    }

    private JWTClaimsSet.Builder claims() {
        return TokenForge.validClaims(gatewayIssuer, Instant.now().plusSeconds(300));
    }

    private String signedByGateway(JWTClaimsSet claims) throws Exception {
        return TokenForge.signedWith(gatewaySigningKey, gatewaySigningKey.getKeyID(), claims);
    }

    // The attack must fail with 401, be recorded as a denied authentication,
    // never reach the tool, and never put the forged token into the log.
    private void assertRefused(MockHttpServletRequestBuilder request, String token) throws Exception {
        mvc.perform(request.header("Authorization", "Bearer " + token))
           .andExpect(status().isUnauthorized());

        Map<String, Object> event = capture.only("authenticate");
        assertEquals("deny", event.get("outcome"));
        assertFalse(((String) event.get("reason")).isBlank());
        assertTrue(capture.events().stream().noneMatch(e -> "tool.call".equals(e.get("event"))),
                "the tool must not have run");
        for (String line : capture.rawLines()) {
            assertFalse(line.contains(token), "a rejected token must never be logged");
        }
    }

    private void assertRefused(String token) throws Exception {
        assertRefused(get("/tools/tickets"), token);
    }

    // ---- control: proves the forging helper builds tokens the gateway accepts ----

    @Test
    void controlATokenBuiltWithTheHelperAndSignedByTheRealKeyIsAccepted() throws Exception {
        String genuine = signedByGateway(claims().build());

        mvc.perform(get("/tools/tickets").header("Authorization", "Bearer " + genuine))
           .andExpect(status().isOk());
    }

    // ---- token forgery ----

    @Test
    void anUnsignedTokenIsRefused() throws Exception {
        assertRefused(TokenForge.unsigned(claims().build()));
    }

    @Test
    void algorithmConfusionWithTheGatewaysPublicKeyAsHmacSecretIsRefused() throws Exception {
        assertRefused(TokenForge.hmacSignedWithPublicKey(gatewaySigningKey, claims().build()));
    }

    @Test
    void anAttackersKeyClaimingTheGatewaysKeyIdIsRefused() throws Exception {
        RSAKey attacker = TokenForge.newKey("attacker");

        assertRefused(TokenForge.signedWith(attacker, gatewaySigningKey.getKeyID(), claims().build()));
    }

    @Test
    void escalatingTheScopeInsideAGenuineTokenBreaksTheSignature() throws Exception {
        String genuine = signedByGateway(claims().build());   // read only
        String forged = TokenForge.tamperedPayload(genuine,
                payload -> payload.put("scope", "tickets:read tickets:comment"));

        assertRefused(post("/tools/tickets/T-1/comments")
                .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"hi\"}"), forged);
    }

    @Test
    void swappingTheUserInsideAGenuineTokenBreaksTheSignature() throws Exception {
        String genuine = signedByGateway(claims().build());
        String forged = TokenForge.tamperedPayload(genuine, payload -> payload.put("sub", "bob"));

        assertRefused(forged);
    }

    @Test
    void swappingTheAgentInsideAGenuineTokenBreaksTheSignature() throws Exception {
        String genuine = signedByGateway(claims().build());
        String forged = TokenForge.tamperedPayload(genuine, payload -> payload.put("act", Map.of("sub", "agent-2")));

        assertRefused(forged);
    }

    // ---- validly signed tokens that break a rule ----

    @Test
    void aSignedTokenForAnotherApiIsRefused() throws Exception {
        assertRefused(signedByGateway(claims().audience(List.of("billing-api")).build()));
    }

    @Test
    void aSignedTokenFromAnotherIssuerIsRefused() throws Exception {
        assertRefused(signedByGateway(claims().issuer("http://evil.example").build()));
    }

    @Test
    void aSignedTokenWithoutAnActorIsRefused() throws Exception {
        JWTClaimsSet noActor = new JWTClaimsSet.Builder()
                .issuer(gatewayIssuer).subject("alice").audience(List.of("tickets-api"))
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .jwtID(UUID.randomUUID().toString()).claim("scope", "tickets:read").build();

        assertRefused(signedByGateway(noActor));
    }

    // ---- replay and probing ----

    @Test
    void aCapturedTokenCanBeReplayedUntilItIsRevokedWhichIsTheAcceptedResidualRisk() throws Exception {
        TokenIssuer.Issued issued = issuer.issueWithId("alice", "agent-1", Set.of("tickets:read"),
                "tickets-api", Instant.now().plusSeconds(300));
        String bearer = "Bearer " + issued.token();

        mvc.perform(get("/tools/tickets").header("Authorization", bearer)).andExpect(status().isOk());
        mvc.perform(get("/tools/tickets").header("Authorization", bearer)).andExpect(status().isOk());

        revocations.revokeToken(issued.id());

        mvc.perform(get("/tools/tickets").header("Authorization", bearer))
           .andExpect(status().isUnauthorized());
        assertEquals("deny", capture.only("authenticate").get("outcome"));
    }

    @Test
    void routesNobodyDefinedAreDeniedEvenWithEveryScope() throws Exception {
        String token = issuer.issue("alice", "agent-1", Set.of("tickets:read", "tickets:comment"),
                "tickets-api", Instant.now().plusSeconds(300));
        String bearer = "Bearer " + token;

        mvc.perform(delete("/tools/tickets/T-1").header("Authorization", bearer))
           .andExpect(status().isForbidden());
        mvc.perform(get("/tools/admin").header("Authorization", bearer))
           .andExpect(status().isForbidden());

        long denials = capture.events().stream()
                .filter(e -> "authorize".equals(e.get("event")) && "deny".equals(e.get("outcome"))).count();
        assertEquals(2, denials);
    }

    @Test
    void aTokenThatExpiredThirtySecondsAgoIsRefused() throws Exception {
        JWTClaimsSet expired = claims()
                .expirationTime(Date.from(Instant.now().minusSeconds(30))).build();

        assertRefused(signedByGateway(expired));
    }
}