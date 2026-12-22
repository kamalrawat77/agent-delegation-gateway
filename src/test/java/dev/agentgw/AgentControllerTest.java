package dev.agentgw;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
class AgentControllerTest {

    @Autowired MockMvc mvc;
    @Autowired AgentRepository repository;

    @BeforeEach
    void clean() {
        repository.deleteAll();
    }

    private static RequestPostProcessor as(String user) {
        return jwt().jwt(j -> j.subject(user));
    }

    private static String body(String agentId, String environment, int ttlDays, String purpose) {
        return """
                {"agentId":"%s","purpose":"%s","environment":"%s","ttlDays":%d}
                """.formatted(agentId, purpose, environment, ttlDays);
    }

    private void register(String user, String agentId) throws Exception {
        mvc.perform(post("/agents").with(as(user)).contentType(MediaType.APPLICATION_JSON)
                .content(body(agentId, "dev", 30, "Ticket triage")))
           .andExpect(status().isCreated());
    }

    @Test
    void withoutATokenIsUnauthorized() throws Exception {
        mvc.perform(post("/agents").contentType(MediaType.APPLICATION_JSON)
                .content(body("agent-1", "dev", 30, "Ticket triage")))
           .andExpect(status().isUnauthorized());
    }

    @Test
    void registerCreatesAnActiveAgentOwnedByTheCaller() throws Exception {
        mvc.perform(post("/agents").with(as("alice")).contentType(MediaType.APPLICATION_JSON)
                .content(body("agent-1", "dev", 30, "Ticket triage")))
           .andExpect(status().isCreated())
           .andExpect(jsonPath("$.agentId").value("agent-1"))
           .andExpect(jsonPath("$.owner").value("alice"))
           .andExpect(jsonPath("$.environment").value("dev"))
           .andExpect(jsonPath("$.state").value("ACTIVE"));
    }

    @Test
    void registeringTwiceIsAConflict() throws Exception {
        register("alice", "agent-1");

        mvc.perform(post("/agents").with(as("bob")).contentType(MediaType.APPLICATION_JSON)
                .content(body("agent-1", "dev", 30, "Hijack")))
           .andExpect(status().isConflict())
           .andExpect(jsonPath("$.error").value("agent is already registered"));
    }

    @Test
    void agentWithoutAPolicyIsABadRequest() throws Exception {
        mvc.perform(post("/agents").with(as("alice")).contentType(MediaType.APPLICATION_JSON)
                .content(body("agent-404", "dev", 30, "Nothing")))
           .andExpect(status().isBadRequest())
           .andExpect(jsonPath("$.error").value("no policy exists for this agent"));
    }

    @Test
    void lifetimeBeyondTheMaximumIsABadRequest() throws Exception {
        mvc.perform(post("/agents").with(as("alice")).contentType(MediaType.APPLICATION_JSON)
                .content(body("agent-1", "dev", 91, "Too long")))
           .andExpect(status().isBadRequest())
           .andExpect(jsonPath("$.error").value("ttlDays must be between 1 and 90"));
    }

    @Test
    void unknownEnvironmentIsABadRequest() throws Exception {
        mvc.perform(post("/agents").with(as("alice")).contentType(MediaType.APPLICATION_JSON)
                .content(body("agent-1", "staging", 30, "Wrong env")))
           .andExpect(status().isBadRequest());
    }

    @Test
    void blankPurposeIsABadRequest() throws Exception {
        mvc.perform(post("/agents").with(as("alice")).contentType(MediaType.APPLICATION_JSON)
                .content(body("agent-1", "dev", 30, "")))
           .andExpect(status().isBadRequest());
    }

    @Test
    void ownerCanReadItsAgentAndOthersGetNotFound() throws Exception {
        register("alice", "agent-1");

        mvc.perform(get("/agents/agent-1").with(as("alice")))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.owner").value("alice"));

        mvc.perform(get("/agents/agent-1").with(as("bob")))
           .andExpect(status().isNotFound());
    }

    @Test
    void listShowsOnlyMyAgents() throws Exception {
        register("alice", "agent-1");
        register("bob", "agent-2");

        mvc.perform(get("/agents").with(as("alice")))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.length()").value(1))
           .andExpect(jsonPath("$[0].agentId").value("agent-1"));
    }

    @Test
    void ownerCanRenewAnActiveAgent() throws Exception {
        register("alice", "agent-1");

        mvc.perform(post("/agents/agent-1/renew").with(as("alice"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"ttlDays\":60}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.state").value("ACTIVE"));
    }

    @Test
    void renewByAnotherUserIsNotFound() throws Exception {
        register("alice", "agent-1");

        mvc.perform(post("/agents/agent-1/renew").with(as("bob"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"ttlDays\":60}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").value("agent not found"));
    }

    @Test
    void renewThatDoesNotExtendIsABadRequest() throws Exception {
        register("alice", "agent-1");

        mvc.perform(post("/agents/agent-1/renew").with(as("alice"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"ttlDays\":10}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("renewal must extend the registration"));
    }

    @Test
    void renewWithoutATokenIsUnauthorized() throws Exception {
        mvc.perform(post("/agents/agent-1/renew")
                .contentType(MediaType.APPLICATION_JSON).content("{\"ttlDays\":60}"))
        .andExpect(status().isUnauthorized());
    }
}