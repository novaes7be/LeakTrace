package io.github.novaes7be.leaktrace.sinks;

import io.github.novaes7be.leaktrace.core.sink.InterceptionPoint;
import io.github.novaes7be.leaktrace.core.sink.Sink;
import io.github.novaes7be.leaktrace.core.sink.SinkInvocation;
import io.github.novaes7be.leaktrace.core.sink.SinkOutcome;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import java.util.List;
import java.util.Optional;

/**
 * Logs via SLF4J: todos os overloads de {@code trace}..{@code error} em implementações de
 * {@code org.slf4j.Logger} (Logback, Log4j2 via ponte, etc.). Mensagem, argumentos e varargs
 * são inspecionados; {@code Marker} e {@code Throwable} passam pela checagem de identidade sem
 * custo extra. Não referencia classes do SLF4J: só nomes.
 */
public final class Slf4jLogSink implements Sink {

    public static final String ID = "log.slf4j";
    static final String LOGGER = "org.slf4j.Logger";
    private static final List<InterceptionPoint> POINTS = List.of(
        point("trace"), point("debug"), point("info"), point("warn"), point("error"));

    @Override
    public String id() {
        return ID;
    }

    @Override
    public SinkType type() {
        return SinkType.LOG;
    }

    @Override
    public List<InterceptionPoint> interceptionPoints() {
        return POINTS;
    }

    @Override
    public SinkOutcome inspect(SinkInvocation invocation) {
        return SinkSupport.inspect(invocation, ID, SinkType.LOG, 0, Integer.MAX_VALUE);
    }

    private static InterceptionPoint point(String level) {
        return new InterceptionPoint(LOGGER, level, Optional.empty(), true);
    }
}
