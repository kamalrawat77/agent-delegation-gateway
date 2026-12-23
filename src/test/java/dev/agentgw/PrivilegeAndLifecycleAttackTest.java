package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
class PrivilegeAndLifecycleAttackTest {

    @Autowired MockMvc mvc;
    @Autowired AgentRepository repository;
    @Autowired RevocationStore revocations;
    @Autowired OwnershipService ownership;
    @Autowired TokenIssuer issuer;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        revocations.clear();
        Instant now = Instant.now();
        repository.save(new AgentRecord("agent-1", "alice", "test", "dev", now, now.plus(Duration.ofDays(30))));
    }

    private void toolCallReturns(String token, int expected) throws Exception {
        mvc.perform(get("/tools/tickets").header("Authorization", "Bearer " + token))
           .andExpect(status().is(expected));
    }

    @Test
    void noOneButAnAdministratorCanReachAnAdminEndpoint() throws Exception {
        List<RequestPostProcessor> impostors = List.of(
                jwt().jwt(j -> j.subject("m").claim("preferred_username", "mallory")),
                jwt().jwt(j -> j.subject("m").claim("preferred_username", "Admin")),   // case matters
                jwt().jwt(j -> j.subject("m")));                                          // no username at all

        for (RequestPostProcessor who : impostors) {
            mvc.perform(post("/admin/revocations/tokens/x").with(who))
               .andExpect(status().isForbidden());
            mvc.perform(post("/admin/revocations/agents/agent-1").with(who))
               .andExpect(status().isForbidden());
            mvc.perform(delete("/admin/revocations/agents/agent-1").with(who))
               .andExpect(status().isForbidden());
            mvc.perform(post("/admin/events/owner-left").with(who)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"ownerSub\":\"alice\"}"))
               .andExpect(status().isForbidden());
            mvc.perform(post("/admin/agents/agent-1/transfer").with(who)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"newOwnerSub\":\"mallory\",\"ttlDays\":30}"))
               .andExpect(status().isForbidden());
        }

        AgentRecord agent = repository.findById("agent-1").orElseThrow();
        assertEquals("alice", agent.getOwnerSub());
        assertEquals(AgentState.ACTIVE, agent.getState());
        assertFalse(revocations.isAgentRevoked("agent-1"));
        assertFalse(revocations.isTokenRevoked("x"));
    }

    @Test
    void aTokenIssuedBeforeAnOwnerLeftStaysDeadEvenAfterTheAgentIsReactivated() throws Exception {
        String oldToken = issuer.issue("alice", "agent-1", Set.of("tickets:read"),
                "tickets-api", Instant.now().plusSeconds(300));
        toolCallReturns(oldToken, 200);

        ownership.ownerLeft("alice");
        toolCallReturns(oldToken, 401);

        // Token issue times have one second resolution, so a token minted in the same second as
        // the cutoff counts as old (fail closed). Wait so that the new token is clearly newer.
        Thread.sleep(1_100);
        ownership.transfer("agent-1", "bob", 30);

        toolCallReturns(oldToken, 401);   // the agent is active again, the old token is still dead

        String newToken = issuer.issue("bob", "agent-1", Set.of("tickets:read"),
                "tickets-api", Instant.now().plusSeconds(300));
        toolCallReturns(newToken, 200);
    }

    @Test
    void aDecommissionedAgentIdCannotBeRegisteredAgainByAnAttacker() throws Exception {
        AgentRecord agent = repository.findById("agent-1").orElseThrow();
        agent.changeState(AgentState.SUSPENDED, Instant.now());
        agent.changeState(AgentState.DECOMMISSIONED, Instant.now());
        repository.save(agent);

        mvc.perform(post("/agents").with(jwt().jwt(j -> j.subject("mallory")))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"agentId\":\"agent-1\",\"purpose\":\"takeover\",\"environment\":\"dev\",\"ttlDays\":30}"))
           .andExpect(status().isConflict());

        assertEquals("alice", repository.findById("agent-1").orElseThrow().getOwnerSub());
        assertEquals(AgentState.DECOMMISSIONED, repository.findById("agent-1").orElseThrow().getState());
    }
}