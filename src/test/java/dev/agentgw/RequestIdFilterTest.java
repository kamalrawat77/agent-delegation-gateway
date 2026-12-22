package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class RequestIdFilterTest {

    private static final String UUID_SHAPE = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    @Autowired MockMvc mvc;

    @Test
    void anIdIsGeneratedWhenNoneIsSent() throws Exception {
        String id = mvc.perform(get("/health")).andExpect(status().isOk())
                .andReturn().getResponse().getHeader("X-Request-Id");

        assertNotNull(id);
        assertTrue(id.matches(UUID_SHAPE));
    }

    @Test
    void aWellFormedIdIsEchoed() throws Exception {
        String id = mvc.perform(get("/health").header("X-Request-Id", "client-123"))
                .andReturn().getResponse().getHeader("X-Request-Id");

        assertEquals("client-123", id);
    }

    @Test
    void aMalformedIdIsReplaced() throws Exception {
        String id = mvc.perform(get("/health").header("X-Request-Id", "bad id with spaces!"))
                .andReturn().getResponse().getHeader("X-Request-Id");

        assertNotEquals("bad id with spaces!", id);
        assertTrue(id.matches(UUID_SHAPE));
    }

    @Test
    void rejectedRequestsGetAnIdToo() throws Exception {
        String id = mvc.perform(get("/tools/tickets")).andExpect(status().isUnauthorized())
                .andReturn().getResponse().getHeader("X-Request-Id");

        assertNotNull(id);
    }
}