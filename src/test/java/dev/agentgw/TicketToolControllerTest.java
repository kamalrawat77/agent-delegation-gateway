package dev.agentgw;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.time.Clock;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import java.time.ZoneOffset;

import org.junit.jupiter.api.BeforeEach;

@SpringBootTest
@AutoConfigureMockMvc
class TicketToolControllerTest {

    private static final String GATEWAY_ISSUER = "http://localhost:8080";   // same default as application.yml

    @Autowired MockMvc mvc;
    @Autowired TokenIssuer issuer;
    @Autowired RSAKey gatewaySigningKey;
    @Autowired RevocationStore revocations;

    @BeforeEach
    void reset() {
        revocations.clear();
    }

    private String token(Set<String> scopes) {
        return issuer.issue("alice", "agent-1", scopes, "tickets-api", Instant.now().plusSeconds(300));
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    @Test
    void noTokenIsUnauthorized() throws Exception {
        mvc.perform(get("/tools/tickets"))
           .andExpect(status().isUnauthorized());
    }

    @Test
    void readScopeCanListTicketsAndActorIsRecorded() throws Exception {
        mvc.perform(get("/tools/tickets").header("Authorization", bearer(token(Set.of("tickets:read")))))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.onBehalfOf").value("alice"))
           .andExpect(jsonPath("$.actor").value("agent-1"))
           .andExpect(jsonPath("$.tickets.length()").value(2));
    }

    @Test
    void readOnlyTokenCannotComment() throws Exception {
        mvc.perform(post("/tools/tickets/T-1/comments")
                .header("Authorization", bearer(token(Set.of("tickets:read"))))
                .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"hi\"}"))
           .andExpect(status().isForbidden());
    }

    @Test
    void commentScopeCanComment() throws Exception {
        mvc.perform(post("/tools/tickets/T-1/comments")
                .header("Authorization", bearer(token(Set.of("tickets:read", "tickets:comment"))))
                .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"Looks fixed\"}"))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.ticketId").value("T-1"))
           .andExpect(jsonPath("$.author").value("agent-1"))
           .andExpect(jsonPath("$.onBehalfOf").value("alice"));
    }

    @Test
    void tokenForAnotherAudienceIsRejected() throws Exception {
        String wrongAudience = issuer.issue("alice", "agent-1", Set.of("tickets:read"),
                "billing-api", Instant.now().plusSeconds(300));

        mvc.perform(get("/tools/tickets").header("Authorization", bearer(wrongAudience)))
           .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        Instant tenMinutesAgo = Instant.now().minusSeconds(600);
        TokenIssuer pastIssuer = new TokenIssuer(
                new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(gatewaySigningKey))),
                Clock.fixed(tenMinutesAgo, ZoneOffset.UTC),     // "now" is 10 minutes ago
                GATEWAY_ISSUER);

        // issued 10 minutes ago, expired 5 minutes ago: well beyond the 60 second tolerance
        String expired = pastIssuer.issue("alice", "agent-1", Set.of("tickets:read"),
                "tickets-api", tenMinutesAgo.plusSeconds(300));

        mvc.perform(get("/tools/tickets").header("Authorization", bearer(expired)))
        .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenSignedByAnotherKeyIsRejected() throws Exception {
        RSAKey attackerKey = newKey();
        TokenIssuer attacker = new TokenIssuer(
                new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(attackerKey))),
                Clock.systemUTC(), GATEWAY_ISSUER);       // right issuer, wrong key
        String forged = attacker.issue("alice", "agent-1", Set.of("tickets:read"),
                "tickets-api", Instant.now().plusSeconds(300));

        mvc.perform(get("/tools/tickets").header("Authorization", bearer(forged)))
           .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenFromAnotherIssuerIsRejected() throws Exception {
        TokenIssuer other = new TokenIssuer(
                new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(gatewaySigningKey))),
                Clock.systemUTC(), "http://evil.example");   // right key, wrong issuer
        String foreign = other.issue("alice", "agent-1", Set.of("tickets:read"),
                "tickets-api", Instant.now().plusSeconds(300));

        mvc.perform(get("/tools/tickets").header("Authorization", bearer(foreign)))
           .andExpect(status().isUnauthorized());
    }

    @Test
    void revokedTokenIsRejectedBeforeItExpires() throws Exception {
        TokenIssuer.Issued issued = issuer.issueWithId("alice", "agent-1", Set.of("tickets:read"),
                "tickets-api", Instant.now().plusSeconds(300));

        mvc.perform(get("/tools/tickets").header("Authorization", bearer(issued.token())))
        .andExpect(status().isOk());

        revocations.revokeToken(issued.id());

        mvc.perform(get("/tools/tickets").header("Authorization", bearer(issued.token())))
        .andExpect(status().isUnauthorized());
    }

    @Test
    void revokingOneTokenLeavesAnotherTokenWorking() throws Exception {
        TokenIssuer.Issued revoked = issuer.issueWithId("alice", "agent-1", Set.of("tickets:read"),
                "tickets-api", Instant.now().plusSeconds(300));
        TokenIssuer.Issued other = issuer.issueWithId("alice", "agent-1", Set.of("tickets:read"),
                "tickets-api", Instant.now().plusSeconds(300));

        revocations.revokeToken(revoked.id());

        mvc.perform(get("/tools/tickets").header("Authorization", bearer(other.token())))
        .andExpect(status().isOk());
    }

    @Test
    void revokedAgentLosesAllItsTokensAndRegainsThemWhenReinstated() throws Exception {
        String token = token(Set.of("tickets:read"));

        revocations.revokeAgent("agent-1");
        mvc.perform(get("/tools/tickets").header("Authorization", bearer(token)))
        .andExpect(status().isUnauthorized());

        revocations.reinstateAgent("agent-1");
        mvc.perform(get("/tools/tickets").header("Authorization", bearer(token)))
        .andExpect(status().isOk());
    }

    private static RSAKey newKey() throws JOSEException {
        return new RSAKeyGenerator(2048).keyID("attacker").generate();
    }
}