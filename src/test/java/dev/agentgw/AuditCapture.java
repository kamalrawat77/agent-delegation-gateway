package dev.agentgw;

import static org.junit.jupiter.api.Assertions.assertEquals;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.slf4j.LoggerFactory;

// Captures what is written to the AUDIT logger so tests can inspect it.
class AuditCapture implements AutoCloseable {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Logger logger = (Logger) LoggerFactory.getLogger(AuditLogger.LOGGER_NAME);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    AuditCapture() {
        appender.start();
        logger.addAppender(appender);
    }

    List<String> rawLines() {
        return appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    List<Map<String, Object>> events() {
        return rawLines().stream().map(AuditCapture::parse).toList();
    }

    Map<String, Object> only(String event) {
        List<Map<String, Object>> matches =
                events().stream().filter(e -> event.equals(e.get("event"))).toList();
        assertEquals(1, matches.size(), "expected exactly one '" + event + "' event in " + rawLines());
        return matches.get(0);
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> details(Map<String, Object> event) {
        return (Map<String, Object>) event.getOrDefault("details", Map.of());
    }

    private static Map<String, Object> parse(String line) {
        try {
            return MAPPER.readValue(line, new TypeReference<Map<String, Object>>() { });
        } catch (Exception e) {
            throw new IllegalStateException("audit line is not valid JSON: " + line, e);
        }
    }

    @Override
    public void close() {
        logger.detachAppender(appender);
        appender.stop();
    }
}