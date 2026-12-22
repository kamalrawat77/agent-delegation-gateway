package dev.agentgw;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

@Component
public class AuditLogger {

    public static final String REQUEST_ID_KEY = "requestId";
    static final String LOGGER_NAME = "AUDIT";

    private static final int MAX_TEXT = 200;
    private static final int MAX_ITEMS = 50;

    private static final Logger audit = LoggerFactory.getLogger(LOGGER_NAME);
    private static final Logger log = LoggerFactory.getLogger(AuditLogger.class);

    private final ObjectMapper mapper = new ObjectMapper();
    private final Clock clock;

    public AuditLogger(Clock clock) {
        this.clock = clock;
    }

    public void allow(String event, String user, String agent, Map<String, Object> details) {
        record(event, "allow", null, user, agent, details);
    }

    public void deny(String event, String reason, String user, String agent, Map<String, Object> details) {
        record(event, "deny", reason, user, agent, details);
    }

    // An action performed by the gateway itself, not a decision about a caller.
    public void system(String event, String reason, String agent, Map<String, Object> details) {
        record(event, "ok", reason, "system", agent, details);
    }

    public void record(String event, String outcome, String reason, String user, String agent,
                       Map<String, Object> details) {
        try {
            audit.info("{}", toJson(event, outcome, reason, user, agent, details));
        } catch (RuntimeException e) {
            // Audit logging must never break the request. Keep the decision, drop the details.
            log.error("audit details for event {} could not be written ({})", clip(event),
                    e.getClass().getSimpleName());
            try {
                audit.info("{}", toJson(event, outcome, reason, user, agent, kv("detailsDropped", true)));
            } catch (RuntimeException second) {
                log.error("audit event {} could not be written", clip(event));
            }
        }
    }

    private String toJson(String event, String outcome, String reason, String user, String agent,
                          Map<String, Object> details) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("ts", clock.instant().toString());
        putText(line, REQUEST_ID_KEY, MDC.get(REQUEST_ID_KEY));
        putText(line, "event", event);
        putText(line, "outcome", outcome);
        putText(line, "reason", reason);
        putText(line, "user", user);
        putText(line, "agent", agent);

        if (details != null && !details.isEmpty()) {
            Map<String, Object> clean = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : details.entrySet()) {
                Object value = normalize(entry.getValue());
                if (value != null) {
                    clean.put(clip(entry.getKey()), value);
                }
            }
            if (!clean.isEmpty()) {
                line.put("details", clean);
            }
        }
        try {
            return mapper.writeValueAsString(line);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("audit event could not be serialized");   // no content in the message
        }
    }

    private static Object normalize(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Boolean || value instanceof Integer || value instanceof Long) {
            return value;
        }
        if (value instanceof Collection<?> items) {
            List<String> texts = new ArrayList<>();
            for (Object item : items) {
                texts.add(clip(String.valueOf(item)));
            }
            Collections.sort(texts);
            if (texts.size() > MAX_ITEMS) {
                int extra = texts.size() - MAX_ITEMS;
                texts = new ArrayList<>(texts.subList(0, MAX_ITEMS));
                texts.add("(+" + extra + " more)");
            }
            return texts;
        }
        return clip(String.valueOf(value));
    }

    private static void putText(Map<String, Object> line, String key, String value) {
        String text = clip(value);
        if (text != null && !text.isBlank()) {
            line.put(key, text);
        }
    }

    static String clip(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= MAX_TEXT ? value : value.substring(0, MAX_TEXT) + "...";
    }

    // Builds a details map from key, value pairs. Pairs with a null value are skipped.
    public static Map<String, Object> kv(Object... pairs) {
        if (pairs.length % 2 != 0) {
            throw new IllegalArgumentException("key/value pairs expected");
        }
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            if (pairs[i + 1] != null) {
                map.put(String.valueOf(pairs[i]), pairs[i + 1]);
            }
        }
        return map;
    }

    // Same as kv, plus the human-readable username of an administrator or other caller.
    public static Map<String, Object> kvAs(Jwt jwt, Object... pairs) {
        Map<String, Object> map = kv(pairs);
        String username = jwt.getClaimAsString("preferred_username");
        if (username != null && !username.isBlank()) {
            map.put("username", username);
        }
        return map;
    }
}