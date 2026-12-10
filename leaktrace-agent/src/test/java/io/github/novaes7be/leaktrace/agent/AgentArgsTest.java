package io.github.novaes7be.leaktrace.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.core.config.AllowlistEntry;
import io.github.novaes7be.leaktrace.core.config.LeakTraceConfig;
import io.github.novaes7be.leaktrace.core.config.RuleConfig;
import io.github.novaes7be.leaktrace.core.event.Severity;
import java.util.List;
import java.util.Optional;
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

    @Test
    void explicitArgumentsWinOverSpringProperties() {
        LeakTraceConfig spring = new LeakTraceConfig(List.of(RuleConfig.enabled("br.cpf")),
            List.of(new AllowlistEntry(Optional.empty(), "a.B#*", "teste")), true, Severity.MEDIUM);

        assertEquals(spring, AgentArgs.merge(null, spring));
        LeakTraceConfig merged = AgentArgs.merge("alertOnly=false", spring);
        assertFalse(merged.alertOnly());
        assertEquals(Severity.MEDIUM, merged.minimumSeverity());
        assertEquals(spring.rules(), merged.rules());
        assertEquals(spring.allowlist(), merged.allowlist());
        assertEquals(Severity.CRITICAL, AgentArgs.merge("minSeverity=CRITICAL", spring).minimumSeverity());
        assertEquals(java.util.Set.of("alertOnly", "minSeverity"),
            AgentArgs.explicitKeys(" alertOnly=true , minSeverity=LOW"));
    }
}
