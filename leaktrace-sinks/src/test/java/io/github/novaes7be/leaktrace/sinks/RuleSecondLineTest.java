package io.github.novaes7be.leaktrace.sinks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.Origin;
import io.github.novaes7be.leaktrace.core.event.Severity;
import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.core.rule.Match;
import io.github.novaes7be.leaktrace.core.rule.Rule;
import io.github.novaes7be.leaktrace.core.sink.SinkOutcome;
import io.github.novaes7be.leaktrace.core.sink.SinkPolicy;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import io.github.novaes7be.leaktrace.core.testing.FakeRule;
import io.github.novaes7be.leaktrace.core.testing.FakeSinkInvocation;
import io.github.novaes7be.leaktrace.core.testing.FakeSinkPolicy;
import io.github.novaes7be.leaktrace.core.testing.FakeTaintLookup;
import io.github.novaes7be.leaktrace.core.testing.TestData;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Regras como segunda linha de defesa (B4.2): achados em texto sem taint. */
class RuleSecondLineTest {

    private static final String SECRET = FakeRule.DEFAULT_MARKER;
    private final FakeTaintLookup taint = new FakeTaintLookup();
    private final FakeRule rule = new FakeRule();
    private final FakeSinkPolicy policy = FakeSinkPolicy.defaults().withRules(rule);
    private final Slf4jLogSink log = new Slf4jLogSink();

    @Test
    void untaintedValueBuiltFromCharsIsFoundByRuleAndMasked() {
        String rebuilt = new String(SECRET.toCharArray());

        SinkOutcome outcome = log.inspect(FakeSinkInvocation.of(taint, policy, "segredo={}", rebuilt));

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class, outcome);
        assertEquals("[MASKED:TOKEN]", replace.replacements().get(1));
        TaintEvent event = replace.events().get(0);
        assertEquals(new Origin(Origin.Kind.RULE, "fake.token", event.origin().location()), event.origin());
        assertEquals(SensitiveType.TOKEN, event.dataType());
        assertEquals(Severity.HIGH, event.severity());
        assertEquals("[MASKED:TOKEN]", event.maskedValue());
        assertTrue(event.propagationPath().isEmpty());
        assertEquals("log.slf4j", event.sink().sinkId());
    }

    @Test
    void ruleMatchesInsideTheMessageAreMaskedInPlace() {
        SinkOutcome outcome = log.inspect(FakeSinkInvocation.of(taint, policy, "a " + SECRET + " b " + SECRET));

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class, outcome);
        assertEquals("a [MASKED:TOKEN] b [MASKED:TOKEN]", replace.replacements().get(0));
        assertEquals(2, replace.events().size());
    }

    @Test
    void taintedSpanWinsOverAnOverlappingRuleMatch() {
        String value = taint.taint(new String(SECRET), TestData.taintInfo(SensitiveType.PASSWORD, Action.MASK));

        SinkOutcome outcome = log.inspect(FakeSinkInvocation.of(taint, policy, "x=" + value + " ok"));

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class, outcome);
        assertEquals(1, replace.events().size());
        assertEquals(Origin.Kind.ANNOTATION, replace.events().get(0).origin().kind());
    }

    @Test
    void wholeTaintedValueIsNotScannedAgain() {
        String value = taint.taint(new String(SECRET), TestData.taintInfo(SensitiveType.TOKEN, Action.MASK));

        SinkOutcome outcome = log.inspect(FakeSinkInvocation.of(taint, policy, "{}", value));

        assertEquals(1, outcome.events().size());
        assertEquals(Origin.Kind.ANNOTATION, outcome.events().get(0).origin().kind());
    }

    @Test
    void editsStayOrderedWhenTheRuleMatchComesFirst() {
        String password = taint.taint(new String("senha-teste-0000"),
            TestData.taintInfo(SensitiveType.PASSWORD, Action.MASK));

        SinkOutcome outcome = log.inspect(FakeSinkInvocation.of(taint, policy, SECRET + " e " + password));

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class, outcome);
        assertEquals("[MASKED:TOKEN] e [PASSWORD]", replace.replacements().get(0));
    }

    @Test
    void firstRuleWinsOnOverlap() {
        FakeRule shorter = new FakeRule("fake.short", SensitiveType.OTHER, Severity.LOW, "SECRET");
        FakeSinkPolicy two = FakeSinkPolicy.defaults().withRules(rule, shorter);

        SinkOutcome outcome = log.inspect(FakeSinkInvocation.of(taint, two, "v=" + SECRET + " SECRET"));

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class, outcome);
        assertEquals(List.of("fake.token", "fake.short"),
            replace.events().stream().map(e -> e.origin().identifier()).toList());
        assertEquals("v=[MASKED:TOKEN] [MASKED:OTHER]", replace.replacements().get(0));
    }

    @Test
    void alertOnlyReportsWithoutChangingTheText() {
        SinkOutcome outcome = log.inspect(FakeSinkInvocation.of(taint, policy.withAlertOnly(), "v=" + SECRET));

        SinkOutcome.Proceed proceed = assertInstanceOf(SinkOutcome.Proceed.class, outcome);
        assertEquals(1, proceed.events().size());
    }

    @Test
    void ruleActionFromConfigurationApplies() {
        SinkOutcome blocked = log.inspect(FakeSinkInvocation.of(taint, actionFor(Action.BLOCK), "v=" + SECRET));
        SinkOutcome alerted = log.inspect(FakeSinkInvocation.of(taint, actionFor(Action.ALERT), "v=" + SECRET));

        assertInstanceOf(SinkOutcome.Block.class, blocked);
        assertInstanceOf(SinkOutcome.Proceed.class, alerted);
    }

    @Test
    void writtenTextIsScannedToo() {
        SinkOutcome outcome = SinkSupport.inspectText(FakeSinkInvocation.of(taint, policy, "ignorado"), "http.servlet",
            SinkType.HTTP_RESPONSE, null, "token=" + SECRET);

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class, outcome);
        assertEquals("token=[MASKED:TOKEN]", replace.replacements().get(0));
    }

    @Test
    void failingRuleNeverBreaksTheCall() {
        Rule broken = new Rule() {
            @Override
            public String id() {
                return "fake.broken";
            }

            @Override
            public SensitiveType type() {
                return SensitiveType.OTHER;
            }

            @Override
            public Severity defaultSeverity() {
                return Severity.LOW;
            }

            @Override
            public List<Match> find(CharSequence text) {
                throw new IllegalStateException("falha simulada");
            }

            @Override
            public String mask(CharSequence value) {
                return "[X]";
            }
        };

        SinkOutcome outcome = log.inspect(FakeSinkInvocation.of(taint, FakeSinkPolicy.defaults().withRules(broken),
            "v=" + SECRET));

        assertEquals(SinkOutcome.clean(), outcome);
    }

    @Test
    void textWithoutMatchesStaysClean() {
        assertEquals(SinkOutcome.clean(), log.inspect(FakeSinkInvocation.of(taint, policy, "nada aqui {}", 42)));
    }

    private SinkPolicy actionFor(Action action) {
        return new SinkPolicy() {
            @Override
            public List<Rule> rules() {
                return List.of(rule);
            }

            @Override
            public Action action(Origin origin, Action declared) {
                return origin.kind() == Origin.Kind.RULE ? action : declared;
            }

            @Override
            public Severity severity(Origin origin, SensitiveType type) {
                return Severity.HIGH;
            }
        };
    }
}
