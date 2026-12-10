package io.github.novaes7be.leaktrace.core.testing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.CodeLocation;
import io.github.novaes7be.leaktrace.core.event.Origin;
import io.github.novaes7be.leaktrace.core.event.Severity;
import io.github.novaes7be.leaktrace.core.rule.Match;
import io.github.novaes7be.leaktrace.core.sink.SinkOutcome;
import io.github.novaes7be.leaktrace.core.taint.TaintInfo;
import io.github.novaes7be.leaktrace.core.taint.TaintedSpan;
import java.util.List;
import org.junit.jupiter.api.Test;

class FakesTest {

    @Test
    void fakeRuleFindsEveryMarkerAndNeverEchoesIt() {
        FakeRule rule = new FakeRule();
        String text = "a " + FakeRule.DEFAULT_MARKER + " b " + FakeRule.DEFAULT_MARKER;

        assertEquals(List.of(new Match(2, 18), new Match(21, 37)), rule.find(text));
        assertFalse(rule.mask(FakeRule.DEFAULT_MARKER).contains(FakeRule.DEFAULT_MARKER));
    }

    @Test
    void fakeTaintLookupUsesIdentity() {
        FakeTaintLookup lookup = new FakeTaintLookup();
        String tainted = lookup.taint(new String("valor"), TestData.taintInfo(SensitiveType.TOKEN, Action.MASK));

        assertTrue(lookup.lookup(tainted).isPresent());
        assertFalse(lookup.lookup(new String("valor")).isPresent());
        assertFalse(lookup.lookup(null).isPresent());
    }

    @Test
    void fakeTaintLookupFindsTaintedValuesInsideText() {
        FakeTaintLookup lookup = new FakeTaintLookup();
        TaintInfo info = TestData.taintInfo(SensitiveType.PASSWORD, Action.MASK);
        String secret = lookup.taint(new String("senha-teste-0000"), info);
        lookup.taint(new String("abc"), info);
        String message = "falha: senha=" + secret + " de novo " + secret;

        List<TaintedSpan> spans = lookup.findIn(message);

        assertEquals(2, spans.size());
        assertEquals(13, spans.get(0).start());
        assertEquals(13 + secret.length(), spans.get(0).end());
        assertTrue(lookup.findIn("sem nada aqui abc").isEmpty());
        assertTrue(lookup.findIn(null).isEmpty());
    }

    @Test
    void fakeTaintLookupPrefersEarlierThenLongerSpan() {
        FakeTaintLookup lookup = new FakeTaintLookup();
        TaintInfo info = TestData.taintInfo(SensitiveType.TOKEN, Action.MASK);
        lookup.taint(new String("token-0000"), info);
        lookup.taint(new String("token-0000-extra"), info);

        List<TaintedSpan> spans = lookup.findIn("x token-0000-extra");

        assertEquals(List.of(new TaintedSpan(2, 18, info)), spans);
    }

    @Test
    void fakeSinkRecordsCallSiteAndReturnsOutcome() {
        SinkOutcome block = new SinkOutcome.Block(List.of(TestData.event()));
        FakeSink sink = FakeSink.returning(block);

        assertEquals(block, sink.inspect(FakeSinkInvocation.of(new FakeTaintLookup(), "msg")));
        assertEquals(List.of(TestData.CALL_SITE), sink.inspectedCallSites());
    }

    @Test
    void fakeSinkPolicyAppliesAlertOnlyAndRuleSeverity() {
        FakeRule rule = new FakeRule();
        FakeSinkPolicy policy = FakeSinkPolicy.defaults().withRules(rule);
        Origin byRule = new Origin(Origin.Kind.RULE, rule.id(), CodeLocation.UNKNOWN);

        assertEquals(Action.BLOCK, policy.action(TestData.ORIGIN, Action.BLOCK));
        assertEquals(Action.ALERT, policy.withAlertOnly().action(TestData.ORIGIN, Action.BLOCK));
        assertEquals(rule.defaultSeverity(), policy.severity(byRule, SensitiveType.TOKEN));
        assertEquals(Severity.HIGH, policy.severity(TestData.ORIGIN, SensitiveType.CPF));
        assertEquals(policy, FakeSinkInvocation.of(new FakeTaintLookup(), policy, "x").policy());
    }

    @Test
    void fakeReporterCollectsEvents() {
        FakeReporter reporter = new FakeReporter();
        reporter.report(TestData.event());
        reporter.close();

        assertEquals(1, reporter.events().size());
        assertEquals(1, reporter.closeCalls());
    }
}
