package io.github.novaes7be.leaktrace.sinks;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.Severity;
import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.core.sink.Sink;
import io.github.novaes7be.leaktrace.core.sink.SinkOutcome;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import io.github.novaes7be.leaktrace.core.taint.TaintInfo;
import io.github.novaes7be.leaktrace.core.taint.TaintLookup;
import io.github.novaes7be.leaktrace.core.taint.TaintedSpan;
import io.github.novaes7be.leaktrace.core.testing.FakeRule;
import io.github.novaes7be.leaktrace.core.testing.FakeSinkInvocation;
import io.github.novaes7be.leaktrace.core.testing.FakeSinkPolicy;
import io.github.novaes7be.leaktrace.core.testing.FakeTaintLookup;
import io.github.novaes7be.leaktrace.core.testing.TestData;
import java.util.List;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class Slf4jLogSinkTest {

    private static final String TOKEN = "tok-teste-0000";
    private final Slf4jLogSink sink = new Slf4jLogSink();
    private final FakeTaintLookup taint = new FakeTaintLookup();
    private final FakeSinkPolicy withRule = FakeSinkPolicy.defaults().withRules(new FakeRule());

    @Test
    void declaresAllLevelsOnLoggerSubtypes() {
        assertEquals(5, sink.interceptionPoints().size());
        assertTrue(sink.interceptionPoints().stream()
            .allMatch(p -> p.className().equals("org.slf4j.Logger") && p.matchSubtypes()));
        assertEquals("log.slf4j", sink.id());
        assertEquals(SinkType.LOG, sink.type());
    }

    @Test
    void cleanCallProceedsWithoutEvents() {
        SinkOutcome outcome = sink.inspect(FakeSinkInvocation.of(taint, "ola {}", "mundo", null, 42));
        assertEquals(SinkOutcome.clean(), outcome);
    }

    @Test
    void maskReplacesTaintedArgumentWithRuleMask() {
        String secret = taint.taint(new String(TOKEN), TestData.taintInfo(SensitiveType.TOKEN, Action.MASK));

        SinkOutcome outcome = sink.inspect(FakeSinkInvocation.of(taint, withRule, "token={}", secret));

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class, outcome);
        assertEquals("[MASKED:TOKEN]", replace.replacements().get(1));
        TaintEvent event = replace.events().get(0);
        assertEquals("[MASKED:TOKEN]", event.maskedValue());
        assertEquals(SinkType.LOG, event.sink().type());
        assertEquals(TestData.CALL_SITE, event.sink().callSite());
        assertEquals(Severity.CRITICAL, event.severity());
    }

    @Test
    void withoutRuleOfTheTypeMaskIsGenericMarker() {
        Object customer = taint.taint(new Object(), TestData.taintInfo(SensitiveType.CPF, Action.MASK));

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class,
            sink.inspect(FakeSinkInvocation.of(taint, "c={}", customer)));

        assertEquals("[CPF]", replace.replacements().get(1));
    }

    @Test
    void varargsArrayIsCopiedWithOnlyTaintedElementReplaced() {
        String secret = taint.taint(new String(TOKEN), TestData.taintInfo(SensitiveType.TOKEN, Action.MASK));
        Object[] args = {"demo", secret, 7};

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class,
            sink.inspect(FakeSinkInvocation.of(taint, withRule, "a={} b={} c={}", args)));

        assertArrayEquals(new Object[] {"demo", "[MASKED:TOKEN]", 7}, (Object[]) replace.replacements().get(1));
        assertEquals(secret, args[1]);
    }

    @Test
    void contentSearchMasksValueInsideConcatenatedMessage() {
        String secret = taint.taint(new String(TOKEN), TestData.taintInfo(SensitiveType.PASSWORD, Action.MASK));
        String message = "falha: senha=" + secret + " fim";

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class,
            sink.inspect(FakeSinkInvocation.of(taint, message)));

        assertEquals("falha: senha=[PASSWORD] fim", replace.replacements().get(0));
        assertFalse(replace.events().get(0).maskedValue().contains(TOKEN));
    }

    @Test
    void blockWinsOverMask() {
        String masked = taint.taint(new String("valor-mask-0000"), TestData.taintInfo(SensitiveType.CPF, Action.MASK));
        String blocked = taint.taint(new String(TOKEN), TestData.taintInfo(SensitiveType.TOKEN, Action.BLOCK));

        SinkOutcome outcome = sink.inspect(FakeSinkInvocation.of(taint, "{} {}", masked, blocked));

        assertEquals(2, assertInstanceOf(SinkOutcome.Block.class, outcome).events().size());
    }

    @Test
    void alertOnlyReportsWithoutChangingArguments() {
        String secret = taint.taint(new String(TOKEN), TestData.taintInfo(SensitiveType.TOKEN, Action.BLOCK));

        SinkOutcome outcome = sink.inspect(
            FakeSinkInvocation.of(taint, FakeSinkPolicy.defaults().withAlertOnly(), "x " + secret, secret));

        assertEquals(2, assertInstanceOf(SinkOutcome.Proceed.class, outcome).events().size());
    }

    @Test
    void internalErrorBecomesClean() {
        TaintLookup broken = new TaintLookup() {
            @Override
            public Optional<TaintInfo> lookup(Object value) {
                throw new IllegalStateException("falha simulada");
            }

            @Override
            public List<TaintedSpan> findIn(CharSequence text) {
                return List.of();
            }
        };

        assertEquals(SinkOutcome.clean(), sink.inspect(FakeSinkInvocation.of(broken, "msg")));
    }

    @Test
    void sinksAreRegisteredInServiceLoader() {
        List<String> ids = ServiceLoader.load(Sink.class).stream()
            .map(p -> p.get().id()).sorted().collect(Collectors.toList());
        assertEquals(List.of("exception.message", "http.header", "http.jackson", "http.servlet", "log.slf4j"), ids);
    }
}
