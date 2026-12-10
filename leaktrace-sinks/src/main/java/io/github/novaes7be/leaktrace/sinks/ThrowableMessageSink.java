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
 * Mensagens de exceção: construtores de {@code java.lang.Throwable} que recebem a mensagem
 * (argumento 0). Toda subclasse passa por eles via {@code super(...)}.
 *
 * <p>Um construtor não pode ser pulado, então BLOCK vira a troca da mensagem por
 * {@link #BLOCKED_MESSAGE}.
 */
public final class ThrowableMessageSink implements Sink {

    public static final String ID = "exception.message";
    public static final String BLOCKED_MESSAGE = "[LeakTrace] mensagem bloqueada: continha dado sensível";
    private static final String THROWABLE = "java.lang.Throwable";
    private static final List<InterceptionPoint> POINTS = List.of(
        ctor("(Ljava/lang/String;)V"),
        ctor("(Ljava/lang/String;Ljava/lang/Throwable;)V"),
        ctor("(Ljava/lang/String;Ljava/lang/Throwable;ZZ)V"));

    @Override
    public String id() {
        return ID;
    }

    @Override
    public SinkType type() {
        return SinkType.EXCEPTION;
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
            SinkOutcome outcome = SinkSupport.inspect(invocation, ID, SinkType.EXCEPTION, 0, 1);
            if (outcome instanceof SinkOutcome.Block block) {
                return new SinkOutcome.Replace(block.events(), Map.of(0, BLOCKED_MESSAGE));
            }
            return outcome;
        } catch (Throwable error) {
            return SinkOutcome.clean();
        }
    }

    private static InterceptionPoint ctor(String descriptor) {
        return new InterceptionPoint(THROWABLE, "<init>", Optional.of(descriptor), false);
    }
}
