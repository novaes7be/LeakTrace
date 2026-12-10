package io.github.novaes7be.leaktrace.sinks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.Severity;
import io.github.novaes7be.leaktrace.core.sink.InterceptionPoint;
import io.github.novaes7be.leaktrace.core.sink.SinkOutcome;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import io.github.novaes7be.leaktrace.core.taint.TaintLookup;
import io.github.novaes7be.leaktrace.core.testing.FakeSinkInvocation;
import io.github.novaes7be.leaktrace.core.testing.FakeSinkPolicy;
import io.github.novaes7be.leaktrace.core.testing.FakeTaintLookup;
import io.github.novaes7be.leaktrace.core.testing.TestData;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class JacksonStringSinkTest {

    private static final String TOKEN = "tok-teste-0000";
    private final JacksonStringSink sink = new JacksonStringSink();
    private final FakeTaintLookup taint = new FakeTaintLookup();

    @Test
    void targetsWriteStringOnBothJacksonVersions() {
        assertEquals(List.of(JacksonStringSink.JACKSON_3, JacksonStringSink.JACKSON_2),
            sink.interceptionPoints().stream().map(InterceptionPoint::className).toList());
        assertTrue(sink.interceptionPoints().stream()
            .allMatch(p -> p.methodName().equals("writeString") && p.matchSubtypes()));
        assertEquals(SinkType.HTTP_RESPONSE, sink.type());
        assertEquals("http.jackson", sink.id());
    }

    @ParameterizedTest
    @ValueSource(strings = {JacksonStringSink.JACKSON_3, JacksonStringSink.JACKSON_2})
    void masksTaintedValueForEachTarget(String generator) {
        String token = taint.taint(new String(TOKEN), TestData.taintInfo(SensitiveType.TOKEN, Action.MASK));
        FakeSinkInvocation invocation = new FakeSinkInvocation(
            new InterceptionPoint(generator, "writeString", Optional.empty(), true),
            TestData.CALL_SITE, taint, FakeSinkPolicy.defaults(), token);

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class, sink.inspect(invocation));

        assertEquals("[TOKEN]", replace.replacements().get(0));
        assertEquals(SinkType.HTTP_RESPONSE, replace.events().get(0).sink().type());
        assertEquals(Severity.CRITICAL, replace.events().get(0).severity());
    }

    @Test
    void valueContainingTaintedTextIsMaskedByContent() {
        String token = taint.taint(new String(TOKEN), TestData.taintInfo(SensitiveType.TOKEN, Action.MASK));

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class,
            sink.inspect(FakeSinkInvocation.of(taint, "Bearer " + token)));

        assertEquals("Bearer [TOKEN]", replace.replacements().get(0));
    }

    @Test
    void blockReplacesInsteadOfSkipping() {
        String token = taint.taint(new String(TOKEN), TestData.taintInfo(SensitiveType.TOKEN, Action.BLOCK));

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class,
            sink.inspect(FakeSinkInvocation.of(taint, token)));

        assertEquals(JacksonStringSink.BLOCKED_VALUE, replace.replacements().get(0));
    }

    @Test
    void nonTextOverloadsAndCleanValuesAreUntouched() {
        char[] chars = taint.taint(TOKEN.toCharArray(), TestData.taintInfo(SensitiveType.TOKEN, Action.MASK));

        assertEquals(SinkOutcome.clean(), sink.inspect(FakeSinkInvocation.of(taint, chars, 0, chars.length)));
        assertEquals(SinkOutcome.clean(), sink.inspect(FakeSinkInvocation.of(taint)));
        assertEquals(SinkOutcome.clean(), sink.inspect(FakeSinkInvocation.of(taint, "demo")));
    }

    @Test
    void alertProceedsAndErrorsBecomeClean() {
        String token = taint.taint(new String(TOKEN), TestData.taintInfo(SensitiveType.TOKEN, Action.ALERT));
        assertInstanceOf(SinkOutcome.Proceed.class, sink.inspect(FakeSinkInvocation.of(taint, token)));

        TaintLookup broken = (TaintLookup) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[] {TaintLookup.class}, (proxy, method, args) -> {
                throw new IllegalStateException("falha simulada");
            });
        assertEquals(SinkOutcome.clean(), sink.inspect(FakeSinkInvocation.of(broken, "x")));
    }
}
