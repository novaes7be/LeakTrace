package io.github.novaes7be.leaktrace.sinks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.sink.InterceptionPoint;
import io.github.novaes7be.leaktrace.core.sink.SinkOutcome;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import io.github.novaes7be.leaktrace.core.testing.FakeSinkInvocation;
import io.github.novaes7be.leaktrace.core.testing.FakeTaintLookup;
import io.github.novaes7be.leaktrace.core.testing.TestData;
import java.util.List;
import org.junit.jupiter.api.Test;

class ServletHeaderSinkTest {

    private static final String TOKEN = "tok-teste-0000";
    private final ServletHeaderSink sink = new ServletHeaderSink();
    private final FakeTaintLookup taint = new FakeTaintLookup();

    @Test
    void targetsSetAndAddHeaderWithStringValue() {
        assertEquals(List.of("setHeader", "addHeader"),
            sink.interceptionPoints().stream().map(InterceptionPoint::methodName).toList());
        assertTrue(sink.interceptionPoints().stream().allMatch(p -> p.className().equals(ServletHeaderSink.RESPONSE)
            && p.descriptor().orElseThrow().equals("(Ljava/lang/String;Ljava/lang/String;)V") && p.matchSubtypes()));
        assertEquals(SinkType.HTTP_RESPONSE, sink.type());
        assertEquals("http.header", sink.id());
    }

    @Test
    void masksOnlyTheValue() {
        String token = taint.taint(new String(TOKEN), TestData.taintInfo(SensitiveType.TOKEN, Action.MASK));
        String name = taint.taint(new String("X-Token"), TestData.taintInfo(SensitiveType.TOKEN, Action.MASK));

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class,
            sink.inspect(FakeSinkInvocation.of(taint, name, "Bearer " + token)));

        assertEquals(java.util.Map.of(1, "Bearer [TOKEN]"), replace.replacements());
        assertEquals(1, replace.events().size());
    }

    @Test
    void blockSkipsTheHeaderAndCleanValuesPass() {
        String token = taint.taint(new String(TOKEN), TestData.taintInfo(SensitiveType.TOKEN, Action.BLOCK));

        assertInstanceOf(SinkOutcome.Block.class, sink.inspect(FakeSinkInvocation.of(taint, "X-Token", token)));
        assertEquals(SinkOutcome.clean(), sink.inspect(FakeSinkInvocation.of(taint, "X-Token", "valor")));
    }
}
