package io.github.novaes7be.leaktrace.agent.advice;

import io.github.novaes7be.leaktrace.agent.bridge.LeakTraceBridge;
import net.bytebuddy.asm.Advice;
import net.bytebuddy.implementation.bytecode.assign.Assigner;

/**
 * Entrada de construtor de sink (ex.: {@code Throwable(String)}), antes da chamada ao
 * superconstrutor. Não há como pular um construtor: o sink converte BLOCK em substituição. Sem
 * {@code suppress}: um tratador de exceção antes do superconstrutor não é verificável, e
 * {@code onSink} já não lança.
 */
public final class ConstructorSinkAdvice {

    private ConstructorSinkAdvice() {
    }

    @Advice.OnMethodEnter
    static void enter(@SinkIndex int sink, @PointIndex int point,
                      @Advice.AllArguments(readOnly = false, typing = Assigner.Typing.DYNAMIC) Object[] arguments) {
        Object[] result = LeakTraceBridge.onSink(sink, point, arguments);
        if (result != null && result != LeakTraceBridge.BLOCKED) {
            arguments = result;
        }
    }
}
