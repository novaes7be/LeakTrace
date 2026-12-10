package io.github.novaes7be.leaktrace.sinks;

import io.github.novaes7be.leaktrace.core.sink.InterceptionPoint;
import io.github.novaes7be.leaktrace.core.sink.Sink;
import io.github.novaes7be.leaktrace.core.sink.SinkInvocation;
import io.github.novaes7be.leaktrace.core.sink.SinkOutcome;
import io.github.novaes7be.leaktrace.core.sink.SinkType;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Corpo de resposta serializado pelo Jackson: {@code writeString} das implementações de
 * {@code JsonGenerator}, no Jackson 3 ({@code tools.jackson}, Spring Boot 4) e no Jackson 2
 * ({@code com.fasterxml.jackson}). Só nomes: não depende do Jackson.
 *
 * <p>Inspeciona só o overload com texto ({@code CharSequence} no argumento 0); os demais
 * ({@code char[]}, {@code SerializableString}, {@code Reader}) seguem intocados. O gerador também
 * serve a JSON que não é resposta HTTP; o tipo do evento assume o caso comum.
 *
 * <p>{@code writeString} devolve o próprio gerador no Jackson 3, então a chamada nunca é pulada:
 * BLOCK vira a troca do valor por {@link #BLOCKED_VALUE}.
 */
public final class JacksonStringSink implements Sink {

    public static final String ID = "http.jackson";
    public static final String BLOCKED_VALUE = "[LeakTrace: bloqueado]";
    static final String JACKSON_3 = "tools.jackson.core.JsonGenerator";
    static final String JACKSON_2 = "com.fasterxml.jackson.core.JsonGenerator";
    private static final List<InterceptionPoint> POINTS = List.of(
        new InterceptionPoint(JACKSON_3, "writeString", Optional.empty(), true),
        new InterceptionPoint(JACKSON_2, "writeString", Optional.empty(), true));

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
        try {
            if (invocation.argumentCount() == 0 || !(invocation.argument(0) instanceof CharSequence)) {
                return SinkOutcome.clean();
            }
            SinkOutcome outcome = SinkSupport.inspect(invocation, ID, SinkType.HTTP_RESPONSE, 0, 1);
            if (outcome instanceof SinkOutcome.Block block) {
                return new SinkOutcome.Replace(block.events(), Map.of(0, BLOCKED_VALUE));
            }
            return outcome;
        } catch (Throwable error) {
            return SinkOutcome.clean();
        }
    }
}
