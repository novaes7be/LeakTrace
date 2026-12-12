package io.github.novaes7be.leaktrace.agent;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.novaes7be.leaktrace.agent.bridge.LeakTraceBridge;
import io.github.novaes7be.leaktrace.annotations.Action;
import io.github.novaes7be.leaktrace.annotations.SensitiveType;
import io.github.novaes7be.leaktrace.core.event.TaintEvent;
import io.github.novaes7be.leaktrace.core.sink.InterceptionPoint;
import io.github.novaes7be.leaktrace.core.sink.Sink;
import io.github.novaes7be.leaktrace.core.sink.SinkInvocation;
import io.github.novaes7be.leaktrace.core.sink.SinkOutcome;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import io.github.novaes7be.leaktrace.core.testing.FakeSinkPolicy;
import io.github.novaes7be.leaktrace.core.testing.TestData;
import io.github.novaes7be.leaktrace.engine.TaintEngine;
import io.github.novaes7be.leaktrace.sinks.SinkSupport;
import java.lang.instrument.Instrumentation;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import net.bytebuddy.agent.ByteBuddyAgent;
import net.bytebuddy.agent.builder.AgentBuilder;
import net.bytebuddy.agent.builder.ResettableClassFileTransformer;
import net.bytebuddy.dynamic.ClassFileLocator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Sinks instrumentados nesta JVM sobre classes de {@code testapp}, acessadas só por reflexão. */
class SinkInstrumentationTest {

    private static final String APP = "io.github.novaes7be.leaktrace.testapp.";
    private static final TaintEngine ENGINE = new TaintEngine();
    private static final List<TaintEvent> EVENTS = new CopyOnWriteArrayList<>();
    private static Instrumentation instrumentation;
    private static ResettableClassFileTransformer transformer;

    @BeforeAll
    static void install() {
        instrumentation = ByteBuddyAgent.install();
        List<Sink> sinks = List.of(
            new TestSink("test.log", SinkType.LOG,
                new InterceptionPoint(APP + "TestLogger", "info", Optional.empty(), true)),
            new TestSink("test.ctor", SinkType.EXCEPTION,
                new InterceptionPoint(APP + "MessageHolder", "<init>", Optional.of("(Ljava/lang/String;)V"), false)),
            new BrokenSink(new InterceptionPoint(APP + "Unstable", "echo", Optional.empty(), false)));
        LeakTraceBridge.install(ENGINE, sinks, FakeSinkPolicy.defaults(), EVENTS::addAll);
        transformer = Installer.installSinks(instrumentation, sinks, ClassFileLocator.NoOp.INSTANCE);
    }

    @AfterAll
    static void uninstall() {
        transformer.reset(instrumentation, AgentBuilder.RedefinitionStrategy.RETRANSFORMATION);
        LeakTraceBridge.uninstall();
    }

    @BeforeEach
    void clear() {
        EVENTS.clear();
    }

    @Test
    void maskedArgumentReachesTheLogger() throws Exception {
        String token = taint("tok-teste-0000", SensitiveType.TOKEN, Action.MASK);
        Object logger = newInstance("RecordingLogger");

        Class<?> caller = Class.forName(APP + "LoggingCaller");
        caller.getMethod("call", Class.forName(APP + "TestLogger"), String.class, Object.class)
            .invoke(null, logger, "t={}", token);

        assertEquals(List.of("t={}", "[TOKEN]"), calls(logger).get(0));
        assertEquals(1, EVENTS.size());
        assertEquals(SinkType.LOG, EVENTS.get(0).sink().type());
        assertEquals(APP + "LoggingCaller", EVENTS.get(0).sink().callSite().className());
        assertEquals("call", EVENTS.get(0).sink().callSite().methodName());
    }

    @Test
    void ignoredCallerKeepsTheValueAndReportsNothing() throws Exception {
        String token = taint("tok-ignorado-0000", SensitiveType.TOKEN, Action.BLOCK);
        Object logger = newInstance("RecordingLogger");

        invoke("IgnoringCaller", "audit", logger, "t={}", token);
        invoke("IgnoringCaller", "viaLambda", logger, "t={}", token);
        Class.forName(APP + "IgnoringCaller$Audit")
            .getMethod("call", Class.forName(APP + "TestLogger"), String.class, Object.class)
            .invoke(null, logger, "t={}", token);

        assertEquals(List.of(List.of("t={}", token), List.of("t={}", token), List.of("t={}", token)), calls(logger));
        assertTrue(EVENTS.isEmpty(), EVENTS.toString());
    }

    @Test
    void ignoreListsOnlyTheNamedTypes() throws Exception {
        String cpf = taint("111.444.777-35", SensitiveType.CPF, Action.MASK);
        String token = taint("tok-visivel-0000", SensitiveType.TOKEN, Action.MASK);
        Object logger = newInstance("RecordingLogger");

        Class.forName(APP + "IgnoringCaller")
            .getMethod("cpfOnly", Class.forName(APP + "TestLogger"), String.class, Object.class, Object.class)
            .invoke(null, logger, "{} {}", cpf, token);
        Class.forName(APP + "IgnoringCaller$Audit")
            .getMethod("call", Class.forName(APP + "TestLogger"), String.class, Object.class)
            .invoke(null, logger, "c={}", cpf);

        assertEquals(List.of(SensitiveType.TOKEN, SensitiveType.CPF),
            EVENTS.stream().map(TaintEvent::dataType).toList());
        assertArrayEquals(new Object[] {"[CPF]", "[TOKEN]"}, (Object[]) calls(logger).get(0).get(1));
    }

    @Test
    void varargsArrayIsReplaced() throws Exception {
        String cpf = taint("111.444.777-35", SensitiveType.CPF, Action.MASK);
        Object logger = newInstance("RecordingLogger");

        logger.getClass().getMethod("info", String.class, Object[].class)
            .invoke(logger, "{} {}", (Object) new Object[] {"Ana", cpf});

        assertArrayEquals(new Object[] {"Ana", "[CPF]"}, (Object[]) calls(logger).get(0).get(1));
    }

    @Test
    void delegationToTheSameSinkReportsOnce() throws Exception {
        String token = taint("tok-alerta-0000", SensitiveType.TOKEN, Action.ALERT);
        Object inner = newInstance("RecordingLogger");
        Class<?> loggerType = Class.forName(APP + "TestLogger");
        Object outer = Class.forName(APP + "DelegatingLogger").getConstructor(loggerType, boolean.class)
            .newInstance(inner, false);

        outer.getClass().getMethod("info", String.class, Object.class).invoke(outer, "t={}", token);

        assertEquals(1, EVENTS.size());
        assertEquals(List.of("t={}", token), calls(inner).get(0));
    }

    @Test
    void exceptionInsideTheSinkKeepsLaterCallsInspected() throws Exception {
        String token = taint("tok-alerta-0001", SensitiveType.TOKEN, Action.ALERT);
        Object inner = newInstance("RecordingLogger");
        Class<?> loggerType = Class.forName(APP + "TestLogger");
        Object failing = Class.forName(APP + "DelegatingLogger").getConstructor(loggerType, boolean.class)
            .newInstance(inner, true);

        assertThrows(java.lang.reflect.InvocationTargetException.class, () -> failing.getClass()
            .getMethod("info", String.class, Object.class).invoke(failing, "t={}", token));
        inner.getClass().getMethod("info", String.class, Object.class).invoke(inner, "t={}", token);

        assertEquals(2, EVENTS.size());
    }

    @Test
    void blockSkipsTheCall() throws Exception {
        String password = taint("senha-teste-0000", SensitiveType.PASSWORD, Action.BLOCK);
        Object logger = newInstance("RecordingLogger");

        logger.getClass().getMethod("info", String.class, Object.class).invoke(logger, "p={}", password);

        assertTrue(calls(logger).isEmpty());
        assertEquals(1, EVENTS.size());
    }

    @Test
    void untaintedCallIsUntouched() throws Exception {
        Object logger = newInstance("RecordingLogger");

        logger.getClass().getMethod("info", String.class, Object.class).invoke(logger, "x={}", "valor");

        assertEquals(List.of("x={}", "valor"), calls(logger).get(0));
        assertTrue(EVENTS.isEmpty());
    }

    @Test
    void constructorArgumentIsMaskedBeforeBeingStored() throws Exception {
        String password = taint("senha-teste-0001", SensitiveType.PASSWORD, Action.MASK);
        Class<?> type = Class.forName(APP + "MessageHolder");

        Object holder = type.getConstructor(String.class).newInstance("falha senha=" + password);

        assertEquals("falha senha=[PASSWORD]", type.getMethod("message").invoke(holder));
        assertEquals(SinkType.EXCEPTION, EVENTS.get(0).sink().type());
    }

    @Test
    void sinkFailureNeverReachesTheCaller() throws Exception {
        taint("qualquer-0000", SensitiveType.OTHER, Action.MASK);
        long errors = LeakTraceBridge.errorCount();
        Object unstable = newInstance("Unstable");

        Object result = unstable.getClass().getMethod("echo", String.class).invoke(unstable, "eco");

        assertEquals("eco", result);
        assertEquals(errors + 1, LeakTraceBridge.errorCount());
    }

    private static String taint(String value, SensitiveType type, Action action) {
        String copy = new String(value);
        ENGINE.mark(copy, TestData.taintInfo(type, action));
        return copy;
    }

    private static void invoke(String type, String method, Object logger, String format, Object argument)
        throws Exception {
        Class.forName(APP + type).getMethod(method, Class.forName(APP + "TestLogger"), String.class, Object.class)
            .invoke(null, logger, format, argument);
    }

    private static Object newInstance(String simpleName) throws Exception {
        return Class.forName(APP + simpleName).getConstructor().newInstance();
    }

    @SuppressWarnings("unchecked")
    private static List<List<Object>> calls(Object logger) throws Exception {
        return (List<List<Object>>) logger.getClass().getMethod("calls").invoke(logger);
    }

    private record TestSink(String id, SinkType type, InterceptionPoint point) implements Sink {

        @Override
        public List<InterceptionPoint> interceptionPoints() {
            return List.of(point);
        }

        @Override
        public SinkOutcome inspect(SinkInvocation invocation) {
            return SinkSupport.inspect(invocation, id, type, 0, Integer.MAX_VALUE);
        }
    }

    private record BrokenSink(InterceptionPoint point) implements Sink {

        @Override
        public String id() {
            return "broken";
        }

        @Override
        public SinkType type() {
            return SinkType.LOG;
        }

        @Override
        public List<InterceptionPoint> interceptionPoints() {
            return List.of(point);
        }

        @Override
        public SinkOutcome inspect(SinkInvocation invocation) {
            throw new IllegalStateException("falha simulada");
        }
    }
}
