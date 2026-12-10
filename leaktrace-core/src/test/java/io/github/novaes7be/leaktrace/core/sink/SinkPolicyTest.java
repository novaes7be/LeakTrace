package io.github.novaes7be.leaktrace.core.sink;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.Severity;
import java.util.EnumSet;
import org.junit.jupiter.api.Test;

class SinkPolicyTest {

    @Test
    void defaultSeverityCoversEveryType() {
        for (SensitiveType type : EnumSet.allOf(SensitiveType.class)) {
            SinkPolicy.defaultSeverity(type);
        }
        assertEquals(Severity.CRITICAL, SinkPolicy.defaultSeverity(SensitiveType.PASSWORD));
        assertEquals(Severity.HIGH, SinkPolicy.defaultSeverity(SensitiveType.CPF));
        assertEquals(Severity.MEDIUM, SinkPolicy.defaultSeverity(SensitiveType.EMAIL));
    }
}
