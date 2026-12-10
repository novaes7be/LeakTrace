package io.github.novaes7be.leaktrace.rules;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.config.AllowlistEntry;
import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import io.github.novaes7be.leaktrace.core.event.Origin;
import io.github.novaes7be.leaktrace.core.event.SinkRef;
import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import io.github.novaes7be.leaktrace.core.testing.FakeRule;
import io.github.novaes7be.leaktrace.core.testing.TestData;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AllowlistMatcherTest {

    private static final CodeLocation AUDIT = new CodeLocation("com.acme.audit.AuditLog", "write", null, 10);
    private static final CodeLocation OTHER = new CodeLocation("com.acme.web.Api", "get", null, 5);
    private static final String FAKE_ID = new FakeRule().id();

    @Test
    void emptyAllowlistAllowsNothing() {
        assertFalse(new AllowlistMatcher(List.of()).isAllowed(Optional.empty(), AUDIT));
    }

    @Test
    void globMatchesClassAndMethod() {
        AllowlistMatcher matcher = new AllowlistMatcher(List.of(
            new AllowlistEntry(Optional.empty(), "com.acme.audit.*", "auditoria exige o dado")));

        assertTrue(matcher.isAllowed(Optional.empty(), AUDIT));
        assertTrue(matcher.isAllowed(Optional.of(FAKE_ID), AUDIT));
        assertFalse(matcher.isAllowed(Optional.empty(), OTHER));
    }

    @Test
    void questionMarkAndExactMethod() {
        AllowlistMatcher matcher = new AllowlistMatcher(List.of(
            new AllowlistEntry(Optional.empty(), "com.acme.web.Ap?#get", "x")));

        assertTrue(matcher.isAllowed(Optional.empty(), OTHER));
        assertFalse(matcher.isAllowed(Optional.empty(), AUDIT));
    }

    @Test
    void ruleIdRestrictsEntry() {
        AllowlistMatcher matcher = new AllowlistMatcher(List.of(
            new AllowlistEntry(Optional.of(FAKE_ID), "*", "regra ruidosa")));

        assertTrue(matcher.isAllowed(Optional.of(FAKE_ID), OTHER));
        assertFalse(matcher.isAllowed(Optional.of("br.cpf"), OTHER));
        assertFalse(matcher.isAllowed(Optional.empty(), OTHER));
    }

    @Test
    void eventFromRuleUsesOriginIdentifier() {
        AllowlistMatcher matcher = new AllowlistMatcher(List.of(
            new AllowlistEntry(Optional.of(FAKE_ID), "com.acme.audit.*", "x")));
        TaintEvent byRule = event(new Origin(Origin.Kind.RULE, FAKE_ID, CodeLocation.UNKNOWN), AUDIT);
        TaintEvent annotated = event(TestData.ORIGIN, AUDIT);

        assertTrue(matcher.isAllowed(byRule));
        assertFalse(matcher.isAllowed(annotated));
    }

    @Test
    void regexCharactersInGlobAreLiteral() {
        AllowlistMatcher matcher = new AllowlistMatcher(List.of(
            new AllowlistEntry(Optional.empty(), "com.acme.audit.AuditLog#write", "x")));

        assertTrue(matcher.isAllowed(Optional.empty(), AUDIT));
        assertFalse(matcher.isAllowed(Optional.empty(),
            new CodeLocation("comXacme.audit.AuditLog", "write", null, 1)));
    }

    private static TaintEvent event(Origin origin, CodeLocation callSite) {
        return new TaintEvent(SensitiveType.TOKEN, "[MASKED:TOKEN]", origin, List.of(),
            new SinkRef("fake.log", SinkType.LOG, callSite), TestData.event().severity(), TestData.NOW);
    }
}
