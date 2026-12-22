package dev.agentgw;

import static dev.agentgw.AuditCapture.details;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class AuditLoggerTest {

    private static final Instant T0 = Instant.parse("2026-01-01T10:00:00Z");

    private final AuditLogger audit = new AuditLogger(Clock.fixed(T0, ZoneOffset.UTC));
    private AuditCapture capture;

    @BeforeEach
    void attach() {
        MDC.clear();
        capture = new AuditCapture();
    }

    @AfterEach
    void detach() {
        capture.close();
        MDC.clear();
    }

    private static final class Bomb {
        @Override
        public String toString() {
            throw new IllegalStateException("boom");
        }
    }

    @Test
    void writesOneJsonLineWithTheCoreFields() {
        audit.deny("delegate", "agent is revoked", "alice", "agent-1",
                AuditLogger.kv("requestedScopes", Set.of("b:read", "a:read"), "ttlSeconds", 300L));

        assertEquals(1, capture.rawLines().size());
        Map<String, Object> event = capture.events().get(0);
        assertEquals("2026-01-01T10:00:00Z", event.get("ts"));
        assertEquals("delegate", event.get("event"));
        assertEquals("deny", event.get("outcome"));
        assertEquals("agent is revoked", event.get("reason"));
        assertEquals("alice", event.get("user"));
        assertEquals("agent-1", event.get("agent"));
        assertEquals(List.of("a:read", "b:read"), details(event).get("requestedScopes"));
        assertEquals(300, details(event).get("ttlSeconds"));
    }

    @Test
    void anAllowEventHasNoReasonAndNoEmptyDetails() {
        audit.allow("tool.call", "alice", "agent-1", null);

        Map<String, Object> event = capture.events().get(0);
        assertEquals("allow", event.get("outcome"));
        assertFalse(event.containsKey("reason"));
        assertFalse(event.containsKey("details"));
    }

    @Test
    void systemEventsAreAttributedToTheSystem() {
        audit.system("agent.suspend", "registration expired", "agent-1", null);

        Map<String, Object> event = capture.events().get(0);
        assertEquals("ok", event.get("outcome"));
        assertEquals("system", event.get("user"));
    }

    @Test
    void theRequestIdFromTheMdcIsIncluded() {
        MDC.put(AuditLogger.REQUEST_ID_KEY, "req-1");

        audit.allow("tool.call", "alice", "agent-1", null);

        assertEquals("req-1", capture.events().get(0).get("requestId"));
    }

    @Test
    void withoutARequestIdTheFieldIsLeftOut() {
        audit.allow("tool.call", "alice", "agent-1", null);

        assertFalse(capture.events().get(0).containsKey("requestId"));
    }

    @Test
    void newlinesAndQuotesCannotForgeASecondLogLine() {
        String hostile = "agent\r\n{\"event\":\"forged\"}";

        audit.deny("delegate", "bad\nreason", "alice", hostile, null);

        assertEquals(1, capture.rawLines().size());
        assertFalse(capture.rawLines().get(0).contains("\n"));
        assertFalse(capture.rawLines().get(0).contains("\r"));
        Map<String, Object> event = capture.events().get(0);
        assertEquals("delegate", event.get("event"));
        assertEquals(hostile, event.get("agent"));
    }

    @Test
    void longTextIsClipped() {
        audit.deny("delegate", "x", "x".repeat(500), null, null);

        String user = (String) capture.events().get(0).get("user");
        assertEquals(203, user.length());
        assertEquals("...", user.substring(200));
    }

    @Test
    void longListsAreSortedAndCapped() {
        Set<String> scopes = IntStream.range(0, 60)
                .mapToObj(i -> String.format("s:%02d", i))
                .collect(Collectors.toSet());

        audit.deny("delegate", "x", "alice", "agent-1", AuditLogger.kv("requestedScopes", scopes));

        @SuppressWarnings("unchecked")
        List<String> logged = (List<String>) details(capture.events().get(0)).get("requestedScopes");
        assertEquals(51, logged.size());
        assertEquals("s:00", logged.get(0));
        assertEquals("s:49", logged.get(49));
        assertEquals("(+10 more)", logged.get(50));
    }

    @Test
    void nullDetailValuesAreSkipped() {
        audit.allow("tool.call", "alice", "agent-1", AuditLogger.kv("a", null, "b", "x"));
        audit.allow("tool.call", "alice", "agent-1", AuditLogger.kv("a", null));

        List<Map<String, Object>> events = capture.events();
        assertEquals(Map.of("b", "x"), details(events.get(0)));
        assertFalse(events.get(1).containsKey("details"));
    }

    @Test
    void aBrokenDetailNeverBreaksTheCallerAndTheCoreFieldsAreStillWritten() {
        assertDoesNotThrow(() -> audit.deny("delegate", "agent is revoked", "alice", "agent-1",
                AuditLogger.kv("bad", new Bomb())));

        Map<String, Object> event = capture.only("delegate");
        assertEquals("deny", event.get("outcome"));
        assertEquals("agent is revoked", event.get("reason"));
        assertEquals(true, details(event).get("detailsDropped"));
    }

    @Test
    void kvNeedsPairs() {
        assertThrows(IllegalArgumentException.class, () -> AuditLogger.kv("only-a-key"));
    }
}