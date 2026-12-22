package dev.agentgw;

import static dev.agentgw.AuditCapture.details;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
class AuditTrailTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String DELEGATE_BODY = """
            {"agentId":"agent-1","scopes":["tickets:read","tickets:delete"],"ttlSeconds":600}
            """;

    @Autowired MockMvc mvc;
    @Autowired AgentRepository agents;
    @Autowired RevocationStore revocations;
    @Autowired TokenIssuer issuer;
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
        capture = new AuditCapture();
    }

    @AfterEach
    void tearDown() {
        capture.close();
    }

    private static RequestPostProcessor user(String subject) {
        return jwt().jwt(j -> j.subject(subject));
    }

    private static RequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("admin-sub").claim("preferred_username", "admin"));
    }

    private static RequestPostProcessor nonAdmin() {
        return jwt().jwt(j -> j.subject("alice-sub").claim("preferred_username", "alice"));
    }

    private TokenIssuer.Issued token(Set<String> scopes) {
        return issuer.issueWithId("alice", "agent-1", scopes, "tickets-api", Instant.now().plusSeconds(300));
    }

    private void delegate(String agentHeader, String body, int expectedStatus) throws Exception {
        mvc.perform(post("/delegate").with(user("alice"))
                .header("X-Agent-Token", agentHeader)
                .contentType(MediaType.APPLICATION_JSON).content(body))
           .andExpect(status().is(expectedStatus));
    }

    // ---- /delegate ----

    @Test
    void anAllowedDelegationIsRecordedAndNoTokenAppearsInTheLog() throws Exception {
        String body = mvc.perform(post("/delegate").with(user("alice"))
                .header("X-Agent-Token", "agent-1-token")
                .contentType(MediaType.APPLICATION_JSON).content(DELEGATE_BODY))
           .andExpect(status().isOk())
           .andReturn().getResponse().getContentAsString();
        Map<String, Object> response = MAPPER.readValue(body, new TypeReference<Map<String, Object>>() { });
        String accessToken = (String) response.get("accessToken");

        Map<String, Object> event = capture.only("delegate");
        assertEquals("allow", event.get("outcome"));
        assertEquals("alice", event.get("user"));
        assertEquals("agent-1", event.get("agent"));
        assertEquals(response.get("tokenId"), details(event).get("tokenId"));
        assertEquals("tickets-api", details(event).get("audience"));
        assertEquals(List.of("tickets:read"), details(event).get("grantedScopes"));
        assertEquals(List.of("tickets:delete", "tickets:read"), details(event).get("requestedScopes"));

        for (String line : capture.rawLines()) {
            assertFalse(line.contains(accessToken), "the access token must never be logged");
            assertFalse(line.contains("agent-1-token"), "the agent token must never be logged");
            assertFalse(line.contains("Bearer"));
        }
    }

    @Test
    void aDeniedDelegationIsRecordedWithItsReason() throws Exception {
        delegate("agent-1-token",
                "{\"agentId\":\"agent-1\",\"scopes\":[\"tickets:delete\"],\"ttlSeconds\":60}", 403);

        Map<String, Object> event = capture.only("delegate");
        assertEquals("deny", event.get("outcome"));
        assertEquals("no requested scope is allowed", event.get("reason"));
        assertEquals("alice", event.get("user"));
        assertEquals("agent-1", event.get("agent"));
        assertEquals(List.of("tickets:delete"), details(event).get("requestedScopes"));
    }

    @Test
    void anUnauthenticatedAgentIsNeverRecordedAsTheAgent() throws Exception {
        mvc.perform(post("/delegate").with(user("alice"))
                .contentType(MediaType.APPLICATION_JSON).content(DELEGATE_BODY))
           .andExpect(status().isUnauthorized());

        Map<String, Object> event = capture.only("delegate");
        assertEquals("agent token required", event.get("reason"));
        assertFalse(event.containsKey("agent"));
        assertEquals("agent-1", details(event).get("claimedAgent"));
    }

    @Test
    void anAgentClaimingAnotherIdentityIsRecordedWithBothNames() throws Exception {
        delegate("agent-2-token", DELEGATE_BODY, 403);

        Map<String, Object> event = capture.only("delegate");
        assertEquals("agent token does not match agentId", event.get("reason"));
        assertEquals("agent-2", event.get("agent"));
        assertEquals("agent-1", details(event).get("claimedAgent"));
    }

    @Test
    void aRevokedAgentIsRecorded() throws Exception {
        revocations.revokeAgent("agent-1");

        delegate("agent-1-token", DELEGATE_BODY, 403);

        assertEquals("agent is revoked", capture.only("delegate").get("reason"));
    }

    // ---- security chains and the tool API ----

    @Test
    void aRequestWithoutATokenIsRecorded() throws Exception {
        mvc.perform(get("/tools/tickets")).andExpect(status().isUnauthorized());

        Map<String, Object> event = capture.only("authenticate");
        assertEquals("deny", event.get("outcome"));
        assertEquals("no credentials presented", event.get("reason"));
        assertEquals("/tools/tickets", details(event).get("path"));
        assertEquals("GET", details(event).get("method"));
        assertFalse(event.containsKey("user"));
    }

    @Test
    void aRevokedTokenIsRejectedAndRecordedWithoutLoggingTheToken() throws Exception {
        TokenIssuer.Issued issued = token(Set.of("tickets:read"));
        revocations.revokeToken(issued.id());

        mvc.perform(get("/tools/tickets").header("Authorization", "Bearer " + issued.token()))
           .andExpect(status().isUnauthorized());

        Map<String, Object> event = capture.only("authenticate");
        assertTrue(((String) event.get("reason")).contains("revoked"), "reason was: " + event.get("reason"));
        for (String line : capture.rawLines()) {
            assertFalse(line.contains(issued.token()), "the rejected token must never be logged");
        }
    }

    @Test
    void aGarbageTokenIsRecordedWithoutEchoingIt() throws Exception {
        mvc.perform(get("/tools/tickets").header("Authorization", "Bearer not-a-real-token"))
           .andExpect(status().isUnauthorized());

        Map<String, Object> event = capture.only("authenticate");
        assertFalse(((String) event.get("reason")).isBlank());
        for (String line : capture.rawLines()) {
            assertFalse(line.contains("not-a-real-token"));
        }
    }

    @Test
    void aTokenWithoutTheRightScopeIsRecordedWithWhatItHad() throws Exception {
        TokenIssuer.Issued issued = token(Set.of("tickets:read"));

        mvc.perform(post("/tools/tickets/T-1/comments")
                .header("Authorization", "Bearer " + issued.token())
                .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"hi\"}"))
           .andExpect(status().isForbidden());

        Map<String, Object> event = capture.only("authorize");
        assertEquals("deny", event.get("outcome"));
        assertEquals("alice", event.get("user"));
        assertEquals("agent-1", event.get("agent"));
        assertEquals("POST", details(event).get("method"));
        assertEquals("/tools/tickets/T-1/comments", details(event).get("path"));
        assertEquals("tickets:read", details(event).get("tokenScope"));
        assertEquals(issued.id(), details(event).get("tokenId"));
        for (String line : capture.rawLines()) {
            assertFalse(line.contains(issued.token()));
        }
    }

    @Test
    void aToolCallRecordsWhoActedForWhomAndEveryLineOfARequestSharesItsId() throws Exception {
        TokenIssuer.Issued issued = token(Set.of("tickets:read"));

        String requestId = mvc.perform(get("/tools/tickets")
                .header("Authorization", "Bearer " + issued.token()))
           .andExpect(status().isOk())
           .andReturn().getResponse().getHeader("X-Request-Id");

        Map<String, Object> event = capture.only("tool.call");
        assertEquals("allow", event.get("outcome"));
        assertEquals("alice", event.get("user"));
        assertEquals("agent-1", event.get("agent"));
        assertEquals("tickets.list", details(event).get("tool"));
        assertEquals(issued.id(), details(event).get("tokenId"));
        assertNotNull(requestId);
        assertEquals(requestId, event.get("requestId"));
    }

    // ---- admin, ownership and agent endpoints ----

    @Test
    void anAdminRevocationIsRecordedWithTheAdminAndTheTarget() throws Exception {
        mvc.perform(post("/admin/revocations/agents/agent-1").with(admin()))
           .andExpect(status().isOk());

        Map<String, Object> event = capture.only("revoke.agent");
        assertEquals("allow", event.get("outcome"));
        assertEquals("admin-sub", event.get("user"));
        assertEquals("agent-1", event.get("agent"));
        assertEquals("admin", details(event).get("username"));
    }

    @Test
    void aNonAdminRevocationAttemptIsRecordedAsDenied() throws Exception {
        mvc.perform(post("/admin/revocations/agents/agent-1").with(nonAdmin()))
           .andExpect(status().isForbidden());

        Map<String, Object> event = capture.only("revoke.agent");
        assertEquals("deny", event.get("outcome"));
        assertEquals("admin only", event.get("reason"));
        assertEquals("alice-sub", event.get("user"));
        assertFalse(revocations.isAgentRevoked("agent-1"));
    }

    @Test
    void ownerLeftRecordsWhichAgentsWereOrphaned() throws Exception {
        mvc.perform(post("/admin/events/owner-left").with(admin())
                .contentType(MediaType.APPLICATION_JSON).content("{\"ownerSub\":\"alice\"}"))
           .andExpect(status().isOk());

        Map<String, Object> event = capture.only("owner.left");
        assertEquals("allow", event.get("outcome"));
        assertEquals("admin-sub", event.get("user"));
        assertEquals("alice", details(event).get("owner"));
        assertEquals(1, details(event).get("orphaned"));
        assertEquals(List.of("agent-1"), details(event).get("orphanedAgents"));
    }

    @Test
    void aFailedTransferIsRecordedWithTheReason() throws Exception {
        mvc.perform(post("/admin/agents/agent-404/transfer").with(admin())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"newOwnerSub\":\"bob\",\"ttlDays\":30}"))
           .andExpect(status().isNotFound());

        Map<String, Object> event = capture.only("agent.transfer");
        assertEquals("deny", event.get("outcome"));
        assertEquals("agent not found", event.get("reason"));
        assertEquals("agent-404", event.get("agent"));
        assertEquals("bob", details(event).get("newOwner"));
    }

    @Test
    void registrationAndADuplicateRegistrationAreRecorded() throws Exception {
        String body = "{\"agentId\":\"agent-2\",\"purpose\":\"secret purpose text\","
                + "\"environment\":\"dev\",\"ttlDays\":30}";

        mvc.perform(post("/agents").with(user("alice")).contentType(MediaType.APPLICATION_JSON).content(body))
           .andExpect(status().isCreated());
        mvc.perform(post("/agents").with(user("bob")).contentType(MediaType.APPLICATION_JSON).content(body))
           .andExpect(status().isConflict());

        List<Map<String, Object>> events = capture.events().stream()
                .filter(e -> "agent.register".equals(e.get("event"))).toList();
        assertEquals(2, events.size());
        assertEquals("allow", events.get(0).get("outcome"));
        assertEquals("alice", events.get(0).get("user"));
        assertEquals("deny", events.get(1).get("outcome"));
        assertEquals("agent is already registered", events.get(1).get("reason"));
        assertEquals("bob", events.get(1).get("user"));
        for (String line : capture.rawLines()) {
            assertFalse(line.contains("secret purpose text"), "free text must not be logged");
        }
    }
}