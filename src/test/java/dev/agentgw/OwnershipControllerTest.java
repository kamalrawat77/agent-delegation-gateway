package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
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
class OwnershipControllerTest {

    @Autowired MockMvc mvc;
    @Autowired AgentRepository repository;
    @Autowired RevocationStore revocations;

    @BeforeEach
    void reset() {
        repository.deleteAll();
        revocations.clear();
        Instant now = Instant.now();
        repository.save(new AgentRecord("agent-1", "alice", "test", "dev", now, now.plus(Duration.ofDays(30))));
    }

    private static RequestPostProcessor named(String username) {
        return jwt().jwt(j -> j.claim("preferred_username", username));
    }

    private static final String LEFT = "{\"ownerSub\":\"alice\"}";
    private static final String TRANSFER = "{\"newOwnerSub\":\"bob\",\"ttlDays\":60}";

    @Test
    void ownerLeftWithoutATokenIsUnauthorized() throws Exception {
        mvc.perform(post("/admin/events/owner-left")
                .contentType(MediaType.APPLICATION_JSON).content(LEFT))
           .andExpect(status().isUnauthorized());
    }

    @Test
    void ownerLeftByANonAdminIsForbiddenAndChangesNothing() throws Exception {
        mvc.perform(post("/admin/events/owner-left").with(named("alice"))
                .contentType(MediaType.APPLICATION_JSON).content(LEFT))
           .andExpect(status().isForbidden())
           .andExpect(jsonPath("$.error").value("admin only"));

        assertEquals(AgentState.ACTIVE, repository.findById("agent-1").orElseThrow().getState());
    }

    @Test
    void adminOwnerLeftOrphansTheAgentsAndRevokesThem() throws Exception {
        mvc.perform(post("/admin/events/owner-left").with(named("admin"))
                .contentType(MediaType.APPLICATION_JSON).content(LEFT))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.orphaned").value(1))
           .andExpect(jsonPath("$.alreadyHandled").value(0));

        assertEquals(AgentState.ORPHANED, repository.findById("agent-1").orElseThrow().getState());
        assertTrue(revocations.isAgentRevoked("agent-1"));
    }

    @Test
    void ownerLeftWithABlankOwnerIsABadRequest() throws Exception {
        mvc.perform(post("/admin/events/owner-left").with(named("admin"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"ownerSub\":\" \"}"))
           .andExpect(status().isBadRequest())
           .andExpect(jsonPath("$.error").value("ownerSub is required"));
    }

    @Test
    void transferByANonAdminIsForbidden() throws Exception {
        mvc.perform(post("/admin/agents/agent-1/transfer").with(named("alice"))
                .contentType(MediaType.APPLICATION_JSON).content(TRANSFER))
           .andExpect(status().isForbidden());

        assertEquals("alice", repository.findById("agent-1").orElseThrow().getOwnerSub());
    }

    @Test
    void adminTransferReassignsAndReactivatesAnOrphanedAgent() throws Exception {
        mvc.perform(post("/admin/events/owner-left").with(named("admin"))
                .contentType(MediaType.APPLICATION_JSON).content(LEFT))
           .andExpect(status().isOk());

        mvc.perform(post("/admin/agents/agent-1/transfer").with(named("admin"))
                .contentType(MediaType.APPLICATION_JSON).content(TRANSFER))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.owner").value("bob"))
           .andExpect(jsonPath("$.state").value("ACTIVE"));

        assertEquals(false, revocations.isAgentRevoked("agent-1"));
    }

    @Test
    void transferOfAnUnknownAgentIsNotFound() throws Exception {
        mvc.perform(post("/admin/agents/agent-404/transfer").with(named("admin"))
                .contentType(MediaType.APPLICATION_JSON).content(TRANSFER))
           .andExpect(status().isNotFound())
           .andExpect(jsonPath("$.error").value("agent not found"));
    }

    @Test
    void transferOfAnAdministratorRevokedAgentIsAConflict() throws Exception {
        revocations.revokeAgent("agent-1");

        mvc.perform(post("/admin/agents/agent-1/transfer").with(named("admin"))
                .contentType(MediaType.APPLICATION_JSON).content(TRANSFER))
           .andExpect(status().isConflict())
           .andExpect(jsonPath("$.error").value("agent is revoked by an administrator, reinstate it first"));
    }

    @Test
    void transferWithABadLifetimeIsABadRequest() throws Exception {
        mvc.perform(post("/admin/agents/agent-1/transfer").with(named("admin"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"newOwnerSub\":\"bob\",\"ttlDays\":0}"))
           .andExpect(status().isBadRequest())
           .andExpect(jsonPath("$.error").value("ttlDays must be between 1 and 90"));
    }
}