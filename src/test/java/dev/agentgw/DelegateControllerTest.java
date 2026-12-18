package dev.agentgw;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class DelegateControllerTest {

    @Autowired
    MockMvc mvc;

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
    void validRequestGrantsOnlyAllowedScopes() throws Exception {
        mvc.perform(post("/delegate")
                .with(jwt().jwt(j -> j.subject("alice")))
                .contentType(MediaType.APPLICATION_JSON).content(VALID))
           .andExpect(status().isOk())
           .andExpect(jsonPath("$.subject").value("alice"))
           .andExpect(jsonPath("$.grantedScopes.length()").value(1))
           .andExpect(jsonPath("$.grantedScopes[0]").value("tickets:read"));
    }

    @Test
    void requestWithNoAllowedScopeIsForbidden() throws Exception {
        mvc.perform(post("/delegate")
                .with(jwt())
                .contentType(MediaType.APPLICATION_JSON).content(NOT_ALLOWED))
           .andExpect(status().isForbidden())
           .andExpect(jsonPath("$.error").value("no requested scope is allowed"));
    }

    @Test
    void blankAgentIdIsABadRequest() throws Exception {
        mvc.perform(post("/delegate")
                .with(jwt())
                .contentType(MediaType.APPLICATION_JSON).content(BLANK_AGENT))
           .andExpect(status().isBadRequest());
    }

    @Test
    void requestWithoutTokenIsUnauthorized() throws Exception {
        mvc.perform(post("/delegate")
                .contentType(MediaType.APPLICATION_JSON).content(VALID))
           .andExpect(status().isUnauthorized());
    }
}