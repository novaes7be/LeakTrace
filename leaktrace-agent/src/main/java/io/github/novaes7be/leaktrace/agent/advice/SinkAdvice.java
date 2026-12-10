package io.github.novaes7be.leaktrace.agent.advice;

import io.github.novaes7be.leaktrace.agent.bridge.LeakTraceBridge;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.implementation.bytecode.assign.Assigner;

/**
 * Entrada de método de sink: consulta a ponte e aplica o desfecho. Retornar {@code true} pula o
 * método (BLOCK); argumentos substituídos são gravados de volta (MASK). Qualquer erro é suprimido
 * e a chamada segue como estava.
 */
public final class SinkAdvice {

    private SinkAdvice() {
    }

    @Advice.OnMethodEnter(skipOn = Advice.OnNonDefaultValue.class, suppress = Throwable.class)
    static boolean enter(@SinkIndex int sink, @PointIndex int point,
                         @Advice.AllArguments(readOnly = false, typing = Assigner.Typing.DYNAMIC) Object[] arguments) {
        if (!LeakTraceBridge.enterSink(sink)) {
            return false;
        }
        Object[] result = LeakTraceBridge.onSink(sink, point, arguments);
        if (result == null) {
            return false;
        }
        if (result == LeakTraceBridge.BLOCKED) {
            return true;
        }
        arguments = result;
        return false;
    }

    /** Roda também quando o método foi pulado ou lançou exceção; equilibra {@code enterSink}. */
    @Advice.OnMethodExit(onThrowable = Throwable.class, suppress = Throwable.class)
    static void exit(@SinkIndex int sink) {
        LeakTraceBridge.exitSink(sink);
    }
}
