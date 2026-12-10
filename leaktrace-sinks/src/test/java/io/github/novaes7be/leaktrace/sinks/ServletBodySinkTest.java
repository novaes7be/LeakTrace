package io.github.novaes7be.leaktrace.sinks;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.sink.InterceptionPoint;
import io.github.novaes7be.leaktrace.core.sink.SinkOutcome;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import io.github.novaes7be.leaktrace.core.taint.TaintLookup;
import io.github.novaes7be.leaktrace.core.testing.FakeSinkInvocation;
import io.github.novaes7be.leaktrace.core.testing.FakeTaintLookup;
import io.github.novaes7be.leaktrace.core.testing.TestData;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ServletBodySinkTest {

    private static final String TOKEN = "tok-teste-0000";
    private final ServletBodySink sink = new ServletBodySink();
    private final FakeTaintLookup taint = new FakeTaintLookup();
    private String token;

    @BeforeEach
    void mark() {
        token = taint.taint(new String(TOKEN), TestData.taintInfo(SensitiveType.TOKEN, Action.MASK));
    }

    @Test
    void targetsServletStreamAndTomcatWriter() {
        Set<String> points = sink.interceptionPoints().stream()
            .map(p -> p.className() + "#" + p.methodName() + p.descriptor().orElseThrow())
            .collect(Collectors.toSet());
        assertTrue(points.contains("jakarta.servlet.ServletOutputStream#write([BII)V"));
        assertTrue(points.contains("org.apache.catalina.connector.CoyoteWriter#write(Ljava/lang/String;II)V"));
        assertTrue(sink.interceptionPoints().stream().allMatch(InterceptionPoint::matchSubtypes));
        assertEquals(SinkType.HTTP_RESPONSE, sink.type());
        assertEquals("http.servlet", sink.id());
    }

    @Test
    void masksBytesInsideRangeAndAdjustsOffsetAndLength() {
        byte[] body = ("xx{\"t\":\"" + token + "\"}yy").getBytes(StandardCharsets.UTF_8);

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class,
            sink.inspect(FakeSinkInvocation.of(taint, body, 2, body.length - 4)));

        byte[] masked = (byte[]) replace.replacements().get(0);
        assertEquals("{\"t\":\"[TOKEN]\"}", new String(masked, StandardCharsets.ISO_8859_1));
        assertEquals(0, replace.replacements().get(1));
        assertEquals(masked.length, replace.replacements().get(2));
    }

    @Test
    void valueOutsideTheRangeIsIgnored() {
        byte[] body = (token + "|limpo").getBytes(StandardCharsets.UTF_8);

        assertEquals(SinkOutcome.clean(), sink.inspect(FakeSinkInvocation.of(taint, body, TOKEN.length(), 6)));
    }

    @Test
    void masksWholeByteArrayAndNonAsciiAroundIsPreserved() {
        byte[] body = ("ç " + token).getBytes(StandardCharsets.UTF_8);

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class,
            sink.inspect(FakeSinkInvocation.of(taint, (Object) body)));

        assertArrayEquals("ç [TOKEN]".getBytes(StandardCharsets.UTF_8), (byte[]) replace.replacements().get(0));
        assertEquals(1, replace.replacements().size());
    }

    @Test
    void masksStringsAndChars() {
        SinkOutcome.Replace whole = assertInstanceOf(SinkOutcome.Replace.class,
            sink.inspect(FakeSinkInvocation.of(taint, token)));
        assertEquals(Map.of(0, "[TOKEN]"), whole.replacements());

        String line = "token=" + token;
        SinkOutcome.Replace ranged = assertInstanceOf(SinkOutcome.Replace.class,
            sink.inspect(FakeSinkInvocation.of(taint, line, 6, TOKEN.length())));
        assertEquals(Map.of(0, "[TOKEN]", 1, 0, 2, 7), ranged.replacements());

        char[] chars = line.toCharArray();
        SinkOutcome.Replace array = assertInstanceOf(SinkOutcome.Replace.class,
            sink.inspect(FakeSinkInvocation.of(taint, (Object) chars)));
        assertArrayEquals("token=[TOKEN]".toCharArray(), (char[]) array.replacements().get(0));
    }

    @Test
    void identityHitMasksTheWholeWrite() {
        char[] secret = taint.taint("abcdefgh".toCharArray(), TestData.taintInfo(SensitiveType.TOKEN, Action.MASK));

        SinkOutcome.Replace replace = assertInstanceOf(SinkOutcome.Replace.class,
            sink.inspect(FakeSinkInvocation.of(taint, secret, 0, secret.length)));

        assertArrayEquals("[TOKEN]".toCharArray(), (char[]) replace.replacements().get(0));
        assertEquals(7, replace.replacements().get(2));
    }

    @Test
    void blockAlertAndCleanCases() {
        String blocked = taint.taint(new String("bloq-teste-0000"),
            TestData.taintInfo(SensitiveType.TOKEN, Action.BLOCK));
        String alerted = taint.taint(new String("alrt-teste-0000"),
            TestData.taintInfo(SensitiveType.TOKEN, Action.ALERT));

        assertInstanceOf(SinkOutcome.Block.class, sink.inspect(FakeSinkInvocation.of(taint, "a " + blocked)));
        assertInstanceOf(SinkOutcome.Proceed.class, sink.inspect(FakeSinkInvocation.of(taint, "a " + alerted)));
        assertEquals(SinkOutcome.clean(), sink.inspect(FakeSinkInvocation.of(taint, "corpo limpo")));
        assertEquals(SinkOutcome.clean(), sink.inspect(FakeSinkInvocation.of(taint)));
        assertEquals(SinkOutcome.clean(), sink.inspect(FakeSinkInvocation.of(taint, 42)));
    }

    @Test
    void errorsBecomeClean() {
        TaintLookup broken = (TaintLookup) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[] {TaintLookup.class}, (proxy, method, args) -> {
                throw new IllegalStateException("falha simulada");
            });

        assertEquals(SinkOutcome.clean(), sink.inspect(FakeSinkInvocation.of(broken, "texto")));
        assertEquals(SinkOutcome.clean(), sink.inspect(FakeSinkInvocation.of(taint, new byte[2], 1, 5)));
    }
}
