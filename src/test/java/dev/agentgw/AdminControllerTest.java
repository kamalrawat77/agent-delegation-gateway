package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

@SpringBootTest
@AutoConfigureMockMvc
class AdminControllerTest {

    @Autowired MockMvc mvc;
    @Autowired RevocationStore revocations;

    @BeforeEach
    void reset() {
        revocations.clear();
    }

    @Test
    void withoutATokenIsUnauthorized() throws Exception {
        mvc.perform(post("/admin/revocations/agents/agent-1"))
           .andExpect(status().isUnauthorized());
    }

    @Test
    void nonAdminUserIsForbiddenAndNothingIsRevoked() throws Exception {
        mvc.perform(post("/admin/revocations/agents/agent-1")
                .with(jwt().jwt(j -> j.claim("preferred_username", "alice"))))
           .andExpect(status().isForbidden());

        assertFalse(revocations.isAgentRevoked("agent-1"));
    }

    @Test
    void adminCanRevokeAToken() throws Exception {
        mvc.perform(post("/admin/revocations/tokens/jti-123")
                .with(jwt().jwt(j -> j.claim("preferred_username", "admin"))))
           .andExpect(status().isOk());

        assertTrue(revocations.isTokenRevoked("jti-123"));
    }

    @Test
    void adminCanRevokeAndReinstateAnAgent() throws Exception {
        mvc.perform(post("/admin/revocations/agents/agent-1")
                .with(jwt().jwt(j -> j.claim("preferred_username", "admin"))))
           .andExpect(status().isOk());
        assertTrue(revocations.isAgentRevoked("agent-1"));

        mvc.perform(delete("/admin/revocations/agents/agent-1")
                .with(jwt().jwt(j -> j.claim("preferred_username", "admin"))))
           .andExpect(status().isOk());
        assertFalse(revocations.isAgentRevoked("agent-1"));
    }

    @Test
    void reinstateDoesNotLiftALifecycleRevocation() throws Exception {
        revocations.revokeForLifecycle("agent-1", Instant.now());

        mvc.perform(delete("/admin/revocations/agents/agent-1")
                .with(jwt().jwt(j -> j.claim("preferred_username", "admin"))))
        .andExpect(status().isOk());

        assertTrue(revocations.isAgentRevoked("agent-1"));
    }
}