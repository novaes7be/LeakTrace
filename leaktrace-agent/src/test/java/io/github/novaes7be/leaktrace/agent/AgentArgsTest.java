package io.github.novaes7be.leaktrace.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.event.Severity;
import org.junit.jupiter.api.Test;

class AgentArgsTest {

    @Test
    void emptyArgsGiveDefaults() {
        assertEquals(LeakTraceConfig.defaults(), AgentArgs.parse(null));
        assertEquals(LeakTraceConfig.defaults(), AgentArgs.parse("  "));
    }

    @Test
    void parsesKnownKeys() {
        LeakTraceConfig config = AgentArgs.parse("alertOnly=true, minSeverity=high");
        assertTrue(config.alertOnly());
        assertEquals(Severity.HIGH, config.minimumSeverity());
        assertFalse(AgentArgs.parse("alertOnly=FALSE").alertOnly());
    }

    @Test
    void rejectsUnknownKeysAndInvalidValues() {
        assertThrows(IllegalArgumentException.class, () -> AgentArgs.parse("foo=bar"));
        assertThrows(IllegalArgumentException.class, () -> AgentArgs.parse("alertOnly=sim"));
        assertThrows(IllegalArgumentException.class, () -> AgentArgs.parse("alertOnly"));
        assertThrows(IllegalArgumentException.class, () -> AgentArgs.parse("minSeverity=ALTA"));
    }
}
