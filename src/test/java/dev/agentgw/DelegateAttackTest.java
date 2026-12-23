package dev.agentgw;

import static dev.agentgw.AuditCapture.details;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.RSAKey;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class DelegateAttackTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired MockMvc mvc;
    @Autowired AgentRepository agents;
    @Autowired RevocationStore revocations;
    @Autowired RSAKey gatewaySigningKey;
    @MockBean AgentAuthenticator agentAuthenticator;

    private AuditCapture capture;

    @BeforeEach
    void setUp() {
        revocations.clear();
        agents.deleteAll();
        Instant now = Instant.now();
        agents.save(new AgentRecord("agent-1", "alice", "test", "dev", now, now.plus(Duration.ofDays(30))));
        given(agentAuthenticator.authenticate("agent-1-token")).willReturn(Optional.of("agent-1"));
        given(agentAuthenticator.authenticate("agent-2-token")).willReturn(Optional.of("agent-2"));
        // What a user's own Keycloak token looks like when presented as an agent token: azp = demo-cli.
        given(agentAuthenticator.authenticate("user-client-token")).willReturn(Optional.of("demo-cli"));
        capture = new AuditCapture();
    }

    @AfterEach
    void tearDown() {
        capture.close();
    }

    private ResultActions delegate(String agentToken, String body) throws Exception {
        return mvc.perform(post("/delegate").with(jwt().jwt(j -> j.subject("alice")))
                .header("X-Agent-Token", agentToken)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String request(String agentId, String scopesJson, String ttlSeconds) {
        return "{\"agentId\":\"%s\",\"scopes\":%s,\"ttlSeconds\":%s}".formatted(agentId, scopesJson, ttlSeconds);
    }

    private String accessTokenOf(ResultActions result) throws Exception {
        String body = result.andReturn().getResponse().getContentAsString();
        Map<String, Object> response = MAPPER.readValue(body, new TypeReference<Map<String, Object>>() { });
        return (String) response.get("accessToken");
    }

    private Jwt decode(String token) throws Exception {
        return NimbusJwtDecoder.withPublicKey(gatewaySigningKey.toRSAPublicKey()).build().decode(token);
    }

    // ---- lifetime ----

    @Test
    void anAgentCannotBuyALongerLifetimeThanItsPolicyAllows() throws Exception {
        for (String wish : List.of("3600", "315360000", String.valueOf(Long.MAX_VALUE))) {
            Jwt token = decode(accessTokenOf(
                    delegate("agent-1-token", request("agent-1", "[\"tickets:read\"]", wish))
                            .andExpect(status().isOk())));

            long lifetime = Duration.between(token.getIssuedAt(), token.getExpiresAt()).getSeconds();
            assertTrue(lifetime <= 300, "lifetime was " + lifetime + " seconds for a request of " + wish);
        }
    }

    @Test
    void zeroAndNegativeLifetimesAreRefused() throws Exception {
        for (String wish : List.of("0", "-1", String.valueOf(Long.MIN_VALUE))) {
            delegate("agent-1-token", request("agent-1", "[\"tickets:read\"]", wish))
                    .andExpect(status().isBadRequest());
        }
    }

    // ---- scope escalation ----

    @Test
    void aScopeStringWithASpaceCannotSmuggleASecondScope() throws Exception {
        delegate("agent-1-token", request("agent-1", "[\"tickets:read tickets:delete\"]", "60"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("no requested scope is allowed"));

        Jwt token = decode(accessTokenOf(
                delegate("agent-1-token",
                        request("agent-1", "[\"tickets:read\",\"tickets:read tickets:delete\"]", "60"))
                        .andExpect(status().isOk())));

        assertEquals("tickets:read", token.getClaimAsString("scope"));
    }

    @Test
    void wildcardsAndLookalikeScopesGrantNothing() throws Exception {
        String lookalikes = "[\"*\",\"tickets:*\",\"TICKETS:READ\",\"tickets:read \",\" tickets:read\","
                + "\"tickets:read,tickets:delete\",\"tickets:read;tickets:delete\",\"tickets:delete\"]";

        delegate("agent-1-token", request("agent-1", lookalikes, "60"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("no requested scope is allowed"));
    }

        @Test
    void extraFieldsInTheBodyCannotChangeAudienceUserAgentOrScope() throws Exception {
        String body = "{\"agentId\":\"agent-1\",\"scopes\":[\"tickets:read\"],\"ttlSeconds\":60,"
                + "\"audience\":\"billing-api\",\"subject\":\"admin\",\"userSub\":\"admin\","
                + "\"act\":{\"sub\":\"agent-2\"},\"scope\":\"tickets:delete\"}";

        Jwt token = decode(accessTokenOf(delegate("agent-1-token", body).andExpect(status().isOk())));

        assertEquals(List.of("tickets-api"), token.getAudience());
        assertEquals("alice", token.getSubject());
        assertEquals("agent-1", token.getClaimAsMap("act").get("sub"));
        assertEquals("tickets:read", token.getClaimAsString("scope"));
    }

    // ---- identity games ----

    @Test
    void aUsersTokenPresentedAsAnAgentTokenGetsNothing() throws Exception {
        delegate("user-client-token", request("agent-1", "[\"tickets:read\"]", "60"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("agent token does not match agentId"));

        delegate("user-client-token", request("demo-cli", "[\"tickets:read\"]", "60"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("unknown agent"));
    }

    @Test
    void anAgentWithAPolicyButNoRegistrationGetsNothing() throws Exception {
        delegate("agent-2-token", request("agent-2", "[\"tickets:read\"]", "60"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("agent not registered"));
    }

    // ---- flooding the audit trail ----

    @Test
    void aHugeAgentIdCannotFloodTheAuditLog() throws Exception {
        delegate("agent-1-token", request("a".repeat(10_000), "[\"tickets:read\"]", "60"))
                .andExpect(status().isForbidden());

        String claimed = (String) details(capture.only("delegate")).get("claimedAgent");
        assertEquals(203, claimed.length());
    }

    @Test
    void thousandsOfScopesCannotFloodTheAuditLog() throws Exception {
        String scopes = IntStream.range(0, 5_000).mapToObj(i -> "\"s" + i + "\"")
                .collect(Collectors.joining(",", "[", "]"));

        delegate("agent-1-token", request("agent-1", scopes, "60")).andExpect(status().isForbidden());

        List<?> logged = (List<?>) details(capture.only("delegate")).get("requestedScopes");
        assertEquals(51, logged.size());
    }
}