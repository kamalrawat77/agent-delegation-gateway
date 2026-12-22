package dev.agentgw;

import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.Instant;

@SpringBootTest
@AutoConfigureMockMvc
class DelegateControllerTest {

        @Autowired
        MockMvc mvc;

        @Autowired
        RevocationStore revocations;

        @Autowired
        AgentRepository agents;

        @MockBean
        AgentAuthenticator agentAuthenticator;      // fake agent check, no Keycloak needed

        @BeforeEach
        void scriptTheFake() {
                revocations.clear();
                agents.deleteAll();
                Instant now = Instant.now();
                agents.save(new AgentRecord("agent-1", "alice", "test", "dev", now, now.plus(Duration.ofDays(30))));
                agents.save(new AgentRecord("agent-2", "alice", "test", "dev", now, now.plus(Duration.ofDays(30))));
                given(agentAuthenticator.authenticate("agent-1-token")).willReturn(Optional.of("agent-1"));
                given(agentAuthenticator.authenticate("agent-2-token")).willReturn(Optional.of("agent-2"));
        }

        private static final String VALID = """
                {"agentId":"agent-1","scopes":["tickets:read","tickets:delete"],"ttlSeconds":600}
                """;

        private static final String NOT_ALLOWED = """
                {"agentId":"agent-1","scopes":["tickets:delete"],"ttlSeconds":60}
                """;

        private static final String BLANK_AGENT = """
                {"agentId":"","scopes":["tickets:read"],"ttlSeconds":60}
                """;

        @Test
        void validUserAndAgentGetOnlyAllowedScopes() throws Exception {
                mvc.perform(post("/delegate")
                .with(jwt().jwt(j -> j.subject("alice")))
                .header("X-Agent-Token", "agent-1-token")
                .contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("alice"))
                .andExpect(jsonPath("$.agent").value("agent-1"))
                .andExpect(jsonPath("$.grantedScopes.length()").value(1))
                .andExpect(jsonPath("$.grantedScopes[0]").value("tickets:read"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.audience").value("tickets-api"))
                .andExpect(jsonPath("$.tokenId").isNotEmpty());
        }

        @Test
        void requestWithNoAllowedScopeIsForbidden() throws Exception {
        mvc.perform(post("/delegate")
                .with(jwt())
                .header("X-Agent-Token", "agent-1-token")
                .contentType(MediaType.APPLICATION_JSON).content(NOT_ALLOWED))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("no requested scope is allowed"));
        }

        @Test
        void blankAgentIdIsABadRequest() throws Exception {
        mvc.perform(post("/delegate")
                .with(jwt())
                .header("X-Agent-Token", "agent-1-token")
                .contentType(MediaType.APPLICATION_JSON).content(BLANK_AGENT))
                .andExpect(status().isBadRequest());
        }

        @Test
        void requestWithoutUserTokenIsUnauthorized() throws Exception {
        mvc.perform(post("/delegate")
                .header("X-Agent-Token", "agent-1-token")
                .contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isUnauthorized());
        }

        @Test
        void requestWithoutAgentTokenIsUnauthorized() throws Exception {
        mvc.perform(post("/delegate")
                .with(jwt())
                .contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("agent token required"));
        }

        @Test
        void invalidAgentTokenIsUnauthorized() throws Exception {
        mvc.perform(post("/delegate")
                .with(jwt())
                .header("X-Agent-Token", "garbage")
                .contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("invalid agent token"));
        }

        @Test
        void agentCannotClaimAnotherAgentsIdentity() throws Exception {
        mvc.perform(post("/delegate")
                .with(jwt())
                .header("X-Agent-Token", "agent-2-token")      // valid token for agent-2
                .contentType(MediaType.APPLICATION_JSON).content(VALID))   // body claims agent-1
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("agent token does not match agentId"));
        }

        @Test
        void revokedAgentCannotGetNewTokens() throws Exception {
                revocations.revokeAgent("agent-1");

                mvc.perform(post("/delegate")
                        .with(jwt())
                        .header("X-Agent-Token", "agent-1-token")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("agent is revoked"));
        }

        @Test
        void userTokenWithoutSubjectIsUnauthorized() throws Exception {
                mvc.perform(post("/delegate")
                        .with(jwt().jwt(j -> j.claims(c -> c.remove("sub"))))
                        .header("X-Agent-Token", "agent-1-token")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("user token has no subject"));
        }

        @Test
        void unregisteredAgentIsForbidden() throws Exception {
                agents.deleteAll();

                mvc.perform(post("/delegate")
                        .with(jwt())
                        .header("X-Agent-Token", "agent-1-token")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("agent not registered"));
        }
}