package io.github.novaes7be.leaktrace.sinks;

import io.github.novaes7be.leaktrace.core.sink.InterceptionPoint;
import io.github.novaes7be.leaktrace.core.sink.Sink;
import io.github.novaes7be.leaktrace.core.sink.SinkInvocation;
import io.github.novaes7be.leaktrace.core.sink.SinkOutcome;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import java.util.List;
import java.util.Optional;

/**
 * Headers de resposta: {@code setHeader} e {@code addHeader} de {@code HttpServletResponse}
 * (Jakarta). Só o valor (argumento 1) é inspecionado. MASK troca o valor; BLOCK não grava o header.
 * Só nomes: não depende da API Servlet.
 */
public final class ServletHeaderSink implements Sink {

    public static final String ID = "http.header";
    static final String RESPONSE = "jakarta.servlet.http.HttpServletResponse";
    private static final Optional<String> NAME_VALUE = Optional.of("(Ljava/lang/String;Ljava/lang/String;)V");
    private static final List<InterceptionPoint> POINTS = List.of(
        new InterceptionPoint(RESPONSE, "setHeader", NAME_VALUE, true),
        new InterceptionPoint(RESPONSE, "addHeader", NAME_VALUE, true));

    @Override
    public String id() {
        return ID;
    }

    @Override
    public SinkType type() {
        return SinkType.HTTP_RESPONSE;
    }

    @Override
    public List<InterceptionPoint> interceptionPoints() {
        return POINTS;
    }

    @Override
    public SinkOutcome inspect(SinkInvocation invocation) {
        return SinkSupport.inspect(invocation, ID, SinkType.HTTP_RESPONSE, 1, 2);
    }
}
