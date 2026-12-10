package io.github.novaes7be.leaktrace.sinks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.sink.SinkOutcome;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import io.github.novaes7be.leaktrace.core.testing.FakeSinkInvocation;
import io.github.novaes7be.leaktrace.core.testing.FakeTaintLookup;
import io.github.novaes7be.leaktrace.core.testing.TestData;
import org.junit.jupiter.api.Test;

class ThrowableMessageSinkTest {

    private static final String PASSWORD = "senha-teste-0000";
    private final ThrowableMessageSink sink = new ThrowableMessageSink();
    private final FakeTaintLookup taint = new FakeTaintLookup();

    @Test
    void declaresThrowableConstructorsWithMessage() {
        assertEquals(3, sink.interceptionPoints().size());
        assertTrue(sink.interceptionPoints().stream().allMatch(p -> p.methodName().equals("<init>")
            && p.className().equals("java.lang.Throwable") && p.descriptor().isPresent()));
        assertEquals(SinkType.EXCEPTION, sink.type());
        assertEquals("exception.message", sink.id());
    }

    @Test
    void masksPasswordInsideMessage() {
        String password = taint.taint(new String(PASSWORD), TestData.taintInfo(SensitiveType.PASSWORD, Action.MASK));
        String message = "Credenciais invalidas: usuario=demo senha=" + password;

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class,
            sink.inspect(FakeSinkInvocation.of(taint, message, new RuntimeException())));

        assertEquals("Credenciais invalidas: usuario=demo senha=[PASSWORD]", replace.replacements().get(0));
        assertEquals(1, replace.replacements().size());
        assertEquals(SinkType.EXCEPTION, replace.events().get(0).sink().type());
    }

    @Test
    void blockBecomesGenericMessage() {
        String password = taint.taint(new String(PASSWORD), TestData.taintInfo(SensitiveType.PASSWORD, Action.BLOCK));

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class,
            sink.inspect(FakeSinkInvocation.of(taint, "x=" + password)));

        assertEquals(ThrowableMessageSink.BLOCKED_MESSAGE, replace.replacements().get(0));
    }

    @Test
    void ignoresNullMessageAndOtherArguments() {
        Object cause = taint.taint(new Object(), TestData.taintInfo(SensitiveType.TOKEN, Action.MASK));

        assertEquals(SinkOutcome.clean(), sink.inspect(FakeSinkInvocation.of(taint, (Object) null)));
        assertEquals(SinkOutcome.clean(), sink.inspect(FakeSinkInvocation.of(taint)));
        assertEquals(SinkOutcome.clean(), sink.inspect(FakeSinkInvocation.of(taint, "ok", cause)));
    }

    @Test
    void alertProceeds() {
        String password = taint.taint(new String(PASSWORD), TestData.taintInfo(SensitiveType.PASSWORD, Action.ALERT));

        assertInstanceOf(SinkOutcome.Proceed.class, sink.inspect(FakeSinkInvocation.of(taint, "x=" + password)));
    }
}
